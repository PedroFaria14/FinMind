# Review da migração Boot/AI e fechamento dos findings

## Escopo e veredito

Revisão especializada somente leitura do diff desde `c0f63ee`, incluindo untracked:
stack Boot/AI/Jackson, adapters, testes, política VEX, evidências e workflow.
Dimensões: correção, legibilidade, arquitetura, segurança e performance.

**Resultado inicial: solicitar ajustes por 2 findings importantes**, sem finding
crítico ou novo caminho de confirmação financeira pela IA. A política VEX não
apresentou bloqueador concreto. Não se declarou prontidão para produção.

Os dois findings foram corrigidos neste incremento e validados pelo autor com
regressões. Isso **não é uma segunda auditoria independente** nem assinatura do
revisor sobre o código posterior. Recomenda-se review humano antes do merge/uso público.

## R1 — reenvios internos do OkHttp

**Problema:** `maxRetries(0)` configura o SDK, mas o transporte subjacente pode fazer
follow-ups, como 408 e 503/Retry-After=0, e recuperação de conexão. A fixture antiga
terminava antes da rede, portanto não exercitava essa camada. Isso pode repetir
processamento/custo no provedor, não lançamentos financeiros no banco.

**Correção:** `ProviderHttpTransport` centraliza a cadeia usada por chat e áudio.
Marca os corpos JSON e multipart como **one-shot**, impedindo replay do corpo já
enviado, e mantém `maxRetries(0)` no SDK. Content-Type, tamanho e escrita continuam
delegados ao corpo original. Não se adicionou um retry manual ou header de confiança.
Uma falha antes de enviar o corpo não significa que um POST foi processado pelo provedor.

**Regressão:** `ProviderTransportTest` usa o OkHttp real com servidor HTTP em
127.0.0.1. Para cada 408, 503 com Retry-After=0, 307 e fechamento após leitura do
POST, chama chat, TTS e STT e verifica **um único request por endpoint**, sem
redirecionamento. A falha sanitizada mantém `PROVIDER_UNAVAILABLE`.
Outro teste entrega resposta válida após atraso: o deadline do cliente deve falhar
antes de recebê-la, comprovando timeout no transporte e não apenas no executor.

## R2 — cardinalidade antes de conversão com perda de informação

**Problema:** Spring AI converte somente certas tools do SDK em `ChatResponse`.
Uma resposta `custom + function` podia virar somente uma function e passar na
contagem posterior, contrariando exatamente uma tool permitida. A custom não era
executada e a confirmação financeira permanecia protegida, mas o guard era incompleto.

**Correção:** `ChatResponseGuard` verifica o envelope original antes da conversão:
uma choice, mensagem válida, zero tools para esclarecimento ou exatamente uma
`function` permitida, com argumentos textuais. Rejeita tipos extras, múltiplas
tools, função legada não suportada e propriedades JSON duplicadas. A allowlist é
compartilhada com `RestrictedToolCallingManager`, que mantém a validação detalhada
dos argumentos antes de despachar/capturar a intenção.

O limitador de bytes está dentro desse interceptor: a leitura do envelope já
está limitada a 2.000.000 bytes. O corpo é fechado e reconstituído sem modificar
seus bytes para o codec do SDK. Erro de validação não inclui corpo, prompt ou chave.

**Regressão:** fixtures `custom` isolada e `custom + getBalance` retornam
`INVALID_RESPONSE`. Permanecem testes de tool confirm proibida, múltiplas functions,
owner extra, JSON duplicado, dinheiro numérico, corpo excessivo e resposta malformada.

## Observações não bloqueantes e garantias

- O review sugeriu teste de deadline HTTP: incluído com loopback neste incremento.
- Captura direta de logs com marcadores pode reforçar o teste futuro. Logging de
  `org.springframework.ai` e `com.openai` permanece OFF e protegido por teste de config;
  não foi identificado vazamento concreto no review.
- VEX continua com único sujeito/CVE e prazo original; sem assinatura inventada,
  `.trivyignore`, renovação, suppressão Spring ou alteração da política para os HIGH.
- Ownership/JWT, valores exatos, confirmação explícita, idempotência, transações,
  códigos do catálogo e migrations não mudaram. Não há novo endpoint/OpenAPI.
- Nenhuma chamada a modelo real foi executada. SDK: fixtures in-process e rede
  somente loopback; smokes/E2E: MOCK.

## Validação do fechamento

- Build limpo completo: **87 unitários + 56 integrações PostgreSQL**, sem skips/falhas.
- A regressão loopback refinada foi repetida separadamente: **5 testes PASS**.
- Frontend: build + **81 testes**, npm audit sem vulnerabilidades reportadas.
- Política draft/gate/VEX: **81 testes**, mantendo falha fechada e prazo original.
- Smokes Docker/recriação, upgrade/restore PostgreSQL e **4 E2E** passaram.
- Scan `.validation/security/1796300928886-09fca944/`: PASS integrado,
  1 crítico bruto gosu, 1 não aplicável aprovado, 0 críticos efetivos, **52 HIGH preservados**.

As contagens se referem a testes lógicos: **309 no total**, não somam novamente a
repetição dos cinco testes de transporte. Evidências locais não substituem o CI
remoto nem uma aprovação de release.
