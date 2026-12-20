# CarameloApp

Mensageiro simples, seguro e de código aberto, com criptografia de ponta a ponta e coleta mínima de dados.

> Privacidade como princípio, não como complicação para o usuário.

**Status:** concepção inicial. Ainda não há versão para instalar. O nome e a identidade visual são provisórios.

## Princípios

- Criptografia de ponta a ponta obrigatória, para mensagens e arquivos.
- Sem publicidade comportamental, rastreamento ou venda de dados.
- O servidor guarda só o necessário para o serviço funcionar.
- Nada de criptografia própria: apenas protocolos e bibliotecas reconhecidos.
- Nenhuma redução silenciosa de segurança: se o envio seguro falhar, o usuário é avisado.

O projeto não promete anonimato absoluto. Para entregar mensagens, o servidor pode precisar processar informações técnicas, como conexões e estado de entrega. A meta é limitar esse processamento e não reter o que for desnecessário.

## Escopo inicial

**Incluído**

- Conversas por texto
- Imagens, vídeos, documentos e outros arquivos
- Entrega de mensagens a destinatários temporariamente offline
- Interface simples e familiar

**Fora do escopo por enquanto**

- Chamadas de voz e de vídeo
- Feed público ou recursos sociais

## Próximas decisões

- [ ] Identificação e adição de contatos (telefone, nome de usuário, convite por link ou QR Code, ou híbrido)
- [ ] Nome definitivo e identidade visual
- [ ] Tecnologias para Android, iOS e eventual versão desktop
- [ ] Protocolo e biblioteca de criptografia
- [ ] Arquitetura do servidor e banco de dados
- [ ] Prazo de retenção de mensagens e arquivos
- [ ] Estratégia de notificações
- [ ] Hospedagem e operação
- [ ] Modelo de sustentabilidade financeira
- [ ] Modelo de ameaças e requisitos de segurança
- [ ] Testes, auditorias e publicação do código

## Licença

O CarameloApp é distribuído sob a [GNU Affero General Public License v3.0](LICENSE) (AGPL-3.0). Você pode usar, estudar, modificar e distribuir o código, inclusive comercialmente. Quem distribuir uma versão, ou oferecer uma versão modificada como serviço em rede, precisa disponibilizar o código-fonte correspondente sob a mesma licença.
