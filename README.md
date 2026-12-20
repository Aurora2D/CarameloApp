# CarameloApp 🐶

Mensageiro simples, seguro e de código aberto, com criptografia de ponta a ponta e coleta mínima de dados.
Com jeito brasileiro: figurinhas feitas pela galera, memes e o mascote Caramelo.

> Privacidade como princípio, não como complicação para o usuário.

**Status:** versão de testes 0.2 para Android, com servidor próprio (Node). Ainda não está na Play Store.
Concepção completa em [`documentacao_mensageiro_privado.txt`](documentacao_mensageiro_privado.txt).

## Princípios

- Criptografia de ponta a ponta obrigatória, para mensagens e arquivos.
- Sem publicidade comportamental, rastreamento ou venda de dados.
- O servidor guarda só o necessário para o serviço funcionar.
- Nada de criptografia própria: apenas protocolos e bibliotecas reconhecidos.
- Nenhuma redução silenciosa de segurança: se o envio seguro falhar, o usuário é avisado.

O projeto não promete anonimato absoluto. Para entregar mensagens, o servidor pode precisar processar informações técnicas, como conexões e estado de entrega. A meta é limitar esse processamento e não reter o que for desnecessário.

## O que tem na versão 0.2

- Cadastro com nome e **@usuario** (sem telefone). Para conversar, chame a pessoa pelo @.
- Texto com ✓ (no servidor), ✓✓ (entregue) e ✓✓ azul (lida), e "digitando…".
- **Segurar a mensagem**: reagir (20 emojis do sistema), responder, copiar, editar (as suas), salvar figurinha,
  informações (enviada, entregue e lida, com horário) e apagar (para todos ou só para mim).
- **Arrastar a mensagem para a esquerda**: responder citando. Tocar na citação leva até a original.
- **Áudio**: com o campo vazio, o botão vira 🎤. Toque para gravar e toque de novo para enviar (🗑 cancela).
- **＋**: câmera (foto ou vídeo), galeria, documento, **Ações** e criar figurinha.
- **Ações**, em tela cheia nos dois celulares: Medo 👻, Risadas 😂, Xingar 🤬 e Inferno ⛈️.
- **Figurinhas**: só as do usuário. Crie a partir de uma foto (com texto de meme), salve as que receber e segure uma para apagar.
- Fotos sem EXIF, vídeos e arquivos de até 16 MB. Mídia da conversa na tela do contato.
- Mensagem que não sai fica com ⚠ e é reenviada sozinha. Nunca existe envio sem cifra.
- Código de segurança por contato e aviso quando a chave de alguém muda. Notificação genérica, sem conteúdo.

Ficou para depois: chamadas, grupos, push instantâneo (com o app fechado, ele confere a cada ~15 min), sigilo futuro
(protocolo Signal), exportar conversa, backup, iOS e desktop.

## Próximas decisões

- [x] Tecnologias: Android nativo (Kotlin + Jetpack Compose) e servidor Node sem dependências
- [x] Protocolo e biblioteca de criptografia, nesta fase: HPKE + Ed25519 pelo Tink (evoluir para o protocolo Signal)
- [x] Prazo de retenção: envelopes não entregues somem em 30 dias; entregues, na hora
- [x] Notificações: genéricas, sem conteúdo; sem push de terceiros por enquanto
- [ ] Identificação e adição de contatos: a 0.2 usa @usuario **provisoriamente** (telefone, link/QR Code ou híbrido seguem em aberto)
- [ ] Nome definitivo e identidade visual
- [ ] iOS e eventual versão desktop
- [ ] Hospedagem e operação definitivas
- [ ] Modelo de sustentabilidade financeira
- [ ] Modelo de ameaças e requisitos de segurança
- [ ] Testes, auditorias, builds reproduzíveis e versões assinadas

## Segurança (resumo)

| O quê | Como |
|---|---|
| Cifra das mensagens e anexos | HPKE (RFC 9180): X25519 + HKDF-SHA256 + AES-256-GCM, pela biblioteca **Tink** do Google |
| Quem mandou | Assinatura Ed25519 sobre `caramelo-msg|<carga>`; a carga diz o destinatário |
| Chaves no celular | Tink `AndroidKeysetManager`, cifradas por chave-mestra no Android Keystore |
| Servidor | Só guarda @ + chaves públicas e envelopes fechados ainda não entregues (máx. 30 dias). Não sabe quem mandou cada envelope. Sem log de IP |
| "Digitando…" | Envelope efêmero: fica só na memória do servidor, 30 s no máximo, nunca no disco |
| Acesso à caixa | Cada pedido assinado com a chave Ed25519 do aparelho (relógio com tolerância de 10 min) |

Limites conhecidos desta versão (estão no plano):
- **Sem sigilo futuro**: as mensagens são cifradas para a chave fixa do aparelho. Se essa chave vazar, mensagens antigas
  capturadas poderiam ser abertas. O próximo passo é adotar o protocolo Signal (libsignal), como diz a documentação.
- A primeira chave de um contato vem do servidor (confiança no primeiro uso). Compare o código de segurança pessoalmente.
- O app aceita `http://` para testes em rede local. Em produção, use o servidor atrás de HTTPS (Tailscale Funnel, Caddy etc.).
- O banco de mensagens no celular não tem cifra própria (depende da cifra do armazenamento do Android).

## Servidor

Node 18+, sem dependências:

```sh
cd servidor
CARAMELO_HOST=0.0.0.0 CARAMELO_PORTA=8799 node servidor.js
```

Variáveis: `CARAMELO_HOST` (padrão `127.0.0.1`), `CARAMELO_PORTA` (`8799`), `CARAMELO_DADOS` (`./dados`),
`CARAMELO_PRAZO_DIAS` (`30`). Dá para ver se está de pé com `GET /v1/saude`.

## App Android

```sh
cd android
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Para já vir com o servidor preenchido no cadastro, coloque em `android/local.properties`:
`caramelo.servidor=https://seu-servidor`.

Requer Android 10 ou mais novo. O APK desta versão é assinado com a chave de depuração do PC (só para testes).

## Licença

O CarameloApp é distribuído sob a [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0). Você pode usar, estudar, modificar e distribuir o código, inclusive comercialmente. Quem distribuir uma versão, ou oferecer uma versão modificada como serviço em rede, precisa disponibilizar o código-fonte correspondente sob a mesma licença.
