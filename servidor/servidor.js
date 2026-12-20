#!/usr/bin/env node
// Caramelo — servidor de entrega (carteiro). Node 18+, sem dependências.
//
// O servidor só guarda:
//   - contas: @usuario + duas chaves públicas (cifra X25519 e assinatura Ed25519);
//   - caixas: envelopes cifrados ainda não entregues (apagados na confirmação ou após PRAZO_DIAS).
// Ele não sabe quem enviou cada envelope (o remetente vai dentro da cifra), não lê o conteúdo
// e não registra IPs nem horários de uso em log.
'use strict';

const http = require('http');
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const crypto = require('crypto');

const PORTA = Number(process.env.CARAMELO_PORTA || 8799);
const HOST = process.env.CARAMELO_HOST || '127.0.0.1';
const DADOS = process.env.CARAMELO_DADOS || path.join(__dirname, 'dados');
const PRAZO_DIAS = Number(process.env.CARAMELO_PRAZO_DIAS || 30);
const MAX_ENVELOPE = 22 * 1024 * 1024;   // ~16 MB de anexo depois do base64 + cifra
const MAX_CAIXA_ITENS = 2000;
const MAX_CAIXA_BYTES = 512 * 1024 * 1024;
const MAX_RESPOSTA_BYTES = 40 * 1024 * 1024;
const TOLERANCIA_RELOGIO_MS = 10 * 60 * 1000;
const ESPERA_MS = 25 * 1000;
// APK para download em GET /baixar (opcional)
const APK = process.env.CARAMELO_APK || '';

const USUARIO_OK = /^[a-z0-9_.]{3,20}$/;
const ARQ_CONTAS = path.join(DADOS, 'contas.json');
const DIR_CAIXAS = path.join(DADOS, 'caixas');

fs.mkdirSync(DIR_CAIXAS, { recursive: true, mode: 0o700 });

/** @type {Record<string, {cifra:string, assina:string, criada:number}>} */
let contas = {};
try { contas = JSON.parse(fs.readFileSync(ARQ_CONTAS, 'utf8')); } catch { contas = {}; }

let gravando = Promise.resolve();
function gravarContas() {
  gravando = gravando.then(async () => {
    const tmp = ARQ_CONTAS + '.tmp';
    await fsp.writeFile(tmp, JSON.stringify(contas), { mode: 0o600 });
    await fsp.rename(tmp, ARQ_CONTAS);
  }).catch((e) => console.error('falha ao gravar contas:', e.message));
  return gravando;
}

// ---------- Ed25519 com chave crua de 32 bytes ----------
const PREFIXO_SPKI_ED25519 = Buffer.from('302a300506032b6570032100', 'hex');
function chaveEd25519(b64) {
  const crua = Buffer.from(b64, 'base64');
  if (crua.length !== 32) throw new Error('chave de assinatura inválida');
  return crypto.createPublicKey({ key: Buffer.concat([PREFIXO_SPKI_ED25519, crua]), format: 'der', type: 'spki' });
}
function assinaturaOk(assinaB64, texto, sigB64) {
  try {
    const sig = Buffer.from(sigB64 || '', 'base64');
    if (sig.length !== 64) return false;
    return crypto.verify(null, Buffer.from(texto, 'utf8'), chaveEd25519(assinaB64), sig);
  } catch { return false; }
}
function relogioOk(ts) {
  return Number.isFinite(ts) && Math.abs(Date.now() - ts) < TOLERANCIA_RELOGIO_MS;
}

// ---------- Caixas ----------
const dirCaixa = (u) => path.join(DIR_CAIXAS, u);
/** usuario -> lista de funções que acordam quem está esperando (long-poll) */
const esperando = new Map();

function acordar(usuario) {
  const lista = esperando.get(usuario);
  if (!lista) return;
  esperando.delete(usuario);
  for (const f of lista) f();
}

async function listarCaixa(usuario) {
  let nomes = [];
  try { nomes = await fsp.readdir(dirCaixa(usuario)); } catch { return []; }
  return nomes.filter((n) => n.endsWith('.bin')).sort();
}

async function tamanhoCaixa(usuario, nomes) {
  let total = 0;
  for (const n of nomes) {
    try { total += (await fsp.stat(path.join(dirCaixa(usuario), n))).size; } catch { /* já saiu */ }
  }
  return total;
}

// Limite simples por IP só em memória (nada é gravado), para conter abuso de envio.
const baldes = new Map();
function dentroDoLimite(ip, custo) {
  const agora = Date.now();
  const b = baldes.get(ip) || { fichas: 120, ts: agora };
  b.fichas = Math.min(120, b.fichas + ((agora - b.ts) / 1000) * 2);
  b.ts = agora;
  if (b.fichas < custo) { baldes.set(ip, b); return false; }
  b.fichas -= custo;
  baldes.set(ip, b);
  return true;
}
setInterval(() => { const lim = Date.now() - 10 * 60 * 1000; for (const [k, v] of baldes) if (v.ts < lim) baldes.delete(k); }, 60 * 1000).unref();

async function varrerExpirados() {
  const limite = Date.now() - PRAZO_DIAS * 24 * 3600 * 1000;
  let usuarios = [];
  try { usuarios = await fsp.readdir(DIR_CAIXAS); } catch { return; }
  for (const u of usuarios) {
    for (const n of await listarCaixa(u)) {
      const ts = Number(n.split('-')[0]);
      if (ts && ts < limite) await fsp.rm(path.join(dirCaixa(u), n), { force: true });
    }
  }
}
setInterval(varrerExpirados, 3600 * 1000).unref();
varrerExpirados();

// ---------- HTTP ----------
function responder(res, status, obj) {
  const corpo = Buffer.from(JSON.stringify(obj));
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': corpo.length,
    'Cache-Control': 'no-store',
  });
  res.end(corpo);
}

function lerCorpo(req, limite) {
  return new Promise((resolve, reject) => {
    const partes = []; let tam = 0;
    req.on('data', (c) => {
      tam += c.length;
      if (tam > limite) { reject(Object.assign(new Error('grande demais'), { status: 413 })); req.destroy(); return; }
      partes.push(c);
    });
    req.on('end', () => {
      try { resolve(JSON.parse(Buffer.concat(partes).toString('utf8') || '{}')); }
      catch { reject(Object.assign(new Error('JSON inválido'), { status: 400 })); }
    });
    req.on('error', reject);
  });
}

const erro = (status, msg) => Object.assign(new Error(msg), { status });

async function registrar(c) {
  const { usuario, cifra, assina, ts, sig } = c;
  if (!USUARIO_OK.test(usuario || '')) throw erro(400, 'nome de usuário inválido (3 a 20: letras minúsculas, números, _ e .)');
  if (Buffer.from(cifra || '', 'base64').length !== 32) throw erro(400, 'chave de cifra inválida');
  if (!relogioOk(ts)) throw erro(400, 'relógio do aparelho fora da hora');
  if (!assinaturaOk(assina, `caramelo-registro|${usuario}|${cifra}|${assina}|${ts}`, sig)) throw erro(403, 'assinatura inválida');
  const atual = contas[usuario];
  if (atual && atual.assina !== assina) throw erro(409, 'esse @ já tem dono');
  if (!atual || atual.cifra !== cifra) {
    contas[usuario] = { cifra, assina, criada: atual ? atual.criada : Math.floor(Date.now() / 86400000) };
    await gravarContas();
  }
  return { ok: true };
}

function autenticar(c, acao, extra = '') {
  const conta = contas[c.usuario];
  if (!conta) throw erro(404, 'conta não encontrada');
  if (!relogioOk(c.ts)) throw erro(400, 'relógio do aparelho fora da hora');
  if (!assinaturaOk(conta.assina, `caramelo-${acao}|${c.usuario}|${c.ts}${extra}`, c.sig)) throw erro(403, 'assinatura inválida');
}

// Efêmeros ("digitando…"): só na memória, somem em 30 s e nunca vão para o disco.
const EFEMERO_MS = 30 * 1000;
const MAX_EFEMERO = 8 * 1024;
/** usuario -> Map(id -> {bin, ts}) */
const efemeros = new Map();
function efemerosDe(usuario) {
  const m = efemeros.get(usuario);
  if (!m) return [];
  const lim = Date.now() - EFEMERO_MS;
  for (const [id, e] of m) if (e.ts < lim) m.delete(id);
  if (!m.size) { efemeros.delete(usuario); return []; }
  return [...m.entries()];
}
setInterval(() => { for (const u of [...efemeros.keys()]) efemerosDe(u); }, 60 * 1000).unref();

async function enviar(c, ip) {
  const { para, dados } = c;
  if (!USUARIO_OK.test(para || '') || !contas[para]) throw erro(404, 'destinatário não existe');
  if (typeof dados !== 'string' || !dados.length) throw erro(400, 'envelope vazio');
  const bin = Buffer.from(dados, 'base64');
  if (c.efemero === true) {
    if (bin.length > MAX_EFEMERO) throw erro(413, 'efêmero grande demais');
    if (!dentroDoLimite(ip, 0.5)) throw erro(429, 'devagar aí!');
    const m = efemeros.get(para) || new Map();
    if (m.size >= 50) m.delete(m.keys().next().value);
    const id = `${Date.now()}-${crypto.randomBytes(8).toString('hex')}`;
    m.set(id, { bin, ts: Date.now() });
    efemeros.set(para, m);
    acordar(para);
    return { ok: true, id };
  }
  if (!dentroDoLimite(ip, 1 + Math.floor(bin.length / (1024 * 1024)))) throw erro(429, 'devagar aí! muitos envios seguidos');
  const nomes = await listarCaixa(para);
  if (nomes.length >= MAX_CAIXA_ITENS || (await tamanhoCaixa(para, nomes)) + bin.length > MAX_CAIXA_BYTES) {
    throw erro(507, 'a caixa do destinatário está cheia');
  }
  await fsp.mkdir(dirCaixa(para), { recursive: true, mode: 0o700 });
  const id = `${Date.now()}-${crypto.randomBytes(8).toString('hex')}`;
  const tmp = path.join(dirCaixa(para), id + '.tmp');
  await fsp.writeFile(tmp, bin, { mode: 0o600 });
  await fsp.rename(tmp, path.join(dirCaixa(para), id + '.bin'));
  acordar(para);
  return { ok: true, id };
}

async function lerCaixa(usuario) {
  const mensagens = []; let total = 0;
  for (const [id, e] of efemerosDe(usuario)) mensagens.push({ id, dados: e.bin.toString('base64') });
  for (const n of await listarCaixa(usuario)) {
    let bin;
    try { bin = await fsp.readFile(path.join(dirCaixa(usuario), n)); } catch { continue; }
    if (mensagens.length && total + bin.length > MAX_RESPOSTA_BYTES) break;
    total += bin.length;
    mensagens.push({ id: n.slice(0, -4), dados: bin.toString('base64') });
  }
  return mensagens;
}

async function caixa(c, req) {
  autenticar(c, 'caixa');
  let mensagens = await lerCaixa(c.usuario);
  if (!mensagens.length && c.esperar) {
    await new Promise((resolve) => {
      const lista = esperando.get(c.usuario) || [];
      let feito = false;
      const fim = () => { if (!feito) { feito = true; clearTimeout(t); resolve(); } };
      const t = setTimeout(fim, ESPERA_MS);
      req.on('close', fim);
      lista.push(fim);
      esperando.set(c.usuario, lista);
    });
    mensagens = await lerCaixa(c.usuario);
  }
  return { mensagens };
}

async function confirmar(c) {
  const ids = Array.isArray(c.ids) ? c.ids.filter((i) => /^\d+-[0-9a-f]{16}$/.test(i)) : [];
  autenticar(c, 'confirma', '|' + ids.join(','));
  const ef = efemeros.get(c.usuario);
  for (const id of ids) {
    if (ef && ef.delete(id)) continue;
    await fsp.rm(path.join(dirCaixa(c.usuario), id + '.bin'), { force: true });
  }
  return { ok: true };
}

async function apagarConta(c) {
  autenticar(c, 'apagar');
  delete contas[c.usuario];
  efemeros.delete(c.usuario);
  await gravarContas();
  await fsp.rm(dirCaixa(c.usuario), { recursive: true, force: true });
  return { ok: true };
}

const servidor = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, 'http://x');
    const ip = req.socket.remoteAddress || '?';
    if (req.method === 'GET' && (url.pathname === '/baixar' || url.pathname === '/baixar/')) {
      if (!APK) throw erro(404, 'download indisponível');
      const st = await fsp.stat(APK).catch(() => null);
      if (!st) throw erro(404, 'download indisponível');
      res.writeHead(200, {
        'Content-Type': 'application/vnd.android.package-archive',
        'Content-Length': st.size,
        'Content-Disposition': `attachment; filename="${path.basename(APK)}"`,
        'Cache-Control': 'no-cache',
      });
      fs.createReadStream(APK).pipe(res);
      return;
    }
    if (req.method === 'GET' && url.pathname === '/v1/saude') return responder(res, 200, { ok: true, nome: 'caramelo', versao: 1 });
    if (req.method === 'GET' && url.pathname.startsWith('/v1/contas/')) {
      if (!dentroDoLimite(ip, 1)) throw erro(429, 'devagar aí!');
      const u = decodeURIComponent(url.pathname.slice('/v1/contas/'.length)).toLowerCase();
      const conta = contas[u];
      if (!conta) throw erro(404, 'ninguém com esse @ no Caramelo');
      return responder(res, 200, { usuario: u, cifra: conta.cifra, assina: conta.assina });
    }
    if (req.method !== 'POST') throw erro(404, 'não encontrado');
    const limite = url.pathname === '/v1/enviar' ? MAX_ENVELOPE : 64 * 1024;
    const c = await lerCorpo(req, limite);
    switch (url.pathname) {
      case '/v1/contas': return responder(res, 200, await registrar(c));
      case '/v1/enviar': return responder(res, 200, await enviar(c, ip));
      case '/v1/caixa': return responder(res, 200, await caixa(c, req));
      case '/v1/confirmar': return responder(res, 200, await confirmar(c));
      case '/v1/apagar-conta': return responder(res, 200, await apagarConta(c));
      default: throw erro(404, 'não encontrado');
    }
  } catch (e) {
    if (!res.headersSent && !res.destroyed) responder(res, e.status || 500, { erro: e.status ? e.message : 'erro interno' });
    if (!e.status) console.error(e);
  }
});
servidor.requestTimeout = 120 * 1000;
servidor.listen(PORTA, HOST, () => console.log(`Caramelo ouvindo em http://${HOST}:${PORTA} (dados em ${DADOS})`));
