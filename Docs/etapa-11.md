# Etapa 11 — migração coordenada e gate crítico local PASS

## Estado verificado em 03/12/2026

Migração aprovada para Spring Boot **4.1.3**, Spring Framework **7.0.11** e
Spring AI **2.0.2**, mantendo Java 21 e os contratos do MVP local.
Build, regressão financeira/voz, Docker e E2E passaram. O novo scan não encontra
os quatro críticos Spring remanescentes da etapa 10.

**Gate integrado local: PASS.** Há **1 crítico bruto**, exclusivamente o finding
gosu já coberto pela VEX aprovada, e **0 críticos efetivos**. Não se declara
ausência de vulnerabilidades ou prontidão para produção: restam findings HIGH,
e a execução remota antiga do GitHub não foi substituída.

## Mudanças implementadas

| Área | Alteração e responsabilidade |
|---|---|
| `backend/pom.xml` | Boot 4.1.3 e BOM AI 2.0.2; starters modulares WebMVC, OAuth2 resource server, Flyway e testes MVC |
| Versões correlatas | Framework 7.0.11, Tomcat 11.0.27 core/EL/WebSocket, Security 7.1.3, Hibernate 7.4.15.Final, Flyway 12.4.0 e Testcontainers 2.0.5 gerenciados pelo Boot; sem override parcial de Framework/Tomcat |
| Serialização REST | Jackson 3.1.8 (`tools.jackson`) em controllers/deserializador monetário, writer de segurança e testes; Jackson 2.21.8 continua transitivo do SDK oficial OpenAI, não é o mapper MVC |
| Chat e voz | Builders Spring AI 2 sobre SDK oficial OpenAI Java 4.80.0 e transporte OkHttp; modelos opcionais de áudio continuam não bloqueando texto |
| Tool calling | `RestrictedToolCallingManager` instalado explicitamente no `ToolCallingAdvisor` do `ChatClient`, em vez do método de builder do modelo obsoleto |
| Falhas e limites | Interceptors OkHttp sanitizam erros sem ler seus corpos e limitam respostas a 2.000.000 bytes, inclusive streaming sem Content-Length; SDK configurado com `maxRetries(0)` |
| Privacidade | Logging de conteúdo `org.springframework.ai` e `com.openai` em OFF, protegido por teste |
| Testes do SDK | Fixture HTTP in-process terminal, sem `chain.proceed`, DNS ou rede externa; exercícios reais de encoding/decoding/tools com credenciais fictícias |

O fluxo continua:

```text
Mensagem autorizada → ChatClient → ToolCallingAdvisor com validação estrita
→ captura de uma intenção → casos de uso e dados próprios
→ proposta → confirmação explícita autenticada → transação financeira + auditoria
```

Não há ferramenta que confirme ou escreva dinheiro. Uma ferramenta `returnDirect`
captura a intenção sem uma segunda chamada ao provedor contendo seu resultado.
STT retorna texto editável; TTS recebe somente mensagem controlada do backend.

### Compatibilidades preservadas deliberadamente

- Framework 7 não inicializa mais `ProblemDetail.type`: a factory agora define
  `about:blank` explicitamente, preservando OpenAPI e o teste existente.
- Jackson 3 rejeita por padrão null/missing para primitivos. A configuração
  `fail-on-null-for-primitives=false` mantém o contrato anterior em que
  `providerConsent` opcional começa em false. Nunca é convertido em consentimento true.
- `fail-on-unknown-properties=true` continua ativo. Valores monetários JSON
  numéricos continuam rejeitados; `BigDecimal`, strings e `NUMERIC(19,2)` preservados.
- Slices MVC usam os novos packages Boot e habilitam explicitamente a configuração
  de segurança apenas do teste; autorização da aplicação não foi desativada.
- Helpers MockMvc aceitam o novo tipo-base comum aos builders JSON e multipart.

Endpoints, status/códigos de `Docs/error-catalog.yaml`, mensagens pt/en, JWT,
ownership, idempotência, transações e migrations V1–V4 foram preservados.
Não existem YAMLs `.agent/` neste projeto; os contratos locais continuam sendo
`Docs/*openapi.yaml`, o catálogo de erros e as regras do `opencode/napkin.md`.
Não se introduziu envelope de outro projeto/biblioteca.

## Validações executadas

| Validação | Resultado |
|---|---|
| `mvnw.cmd -B -Pintegration clean verify` | **81 unitários + 56 IT**, sem falhas/erros/skips; PostgreSQL real descartável |
| `npm run build` | PASS, bundle de produção Angular |
| `npm test -- --watch=false` | **81 testes** PASS |
| `npm audit --audit-level=high` | 0 vulnerabilidades no inventário npm avaliado |
| Testes Node do draft/gate/VEX | **81 testes** PASS, incluindo bloqueio por expiração/divergência e ausência de ampliações |
| `node tools/container-smoke.mjs` | PASS: hardening, voz, finanças, replay, isolamento, recriação, DNS e indisponibilidade do banco |
| `node tools/postgres-upgrade-smoke.mjs` | PASS: 17.7→17.12 no mesmo volume descartável, histórico/checksums, saldo/auditoria e restore de backup antigo |
| `node tools/e2e.mjs` | **4 E2E** PASS em navegador contra a produção Docker MOCK |
| `node tools/image-scan.mjs` | PASS integrado; JSONs brutos preservados |
| Redocly CLI 2.12.0 | OpenAPI válido, sem mudanças de contrato; permanecem 2 warnings conhecidos: licença pendente e servidor localhost |
| actionlint | Workflow validado, sem diagnóstico; nenhuma execução remota nova |
| Compose / diff | Ambos os arquivos Compose válidos; `git diff --check` sem erros |

Total das suítes acima: **303 testes**, além dos smokes e scan.
A primeira repetição após a retomada foi bloqueada porque Docker estava parado;
após iniciar Docker Desktop, o comando completo foi repetido e passou.
Não houve substituição por H2, remoção de asserções de contrato ou skips para passar.
Avisos de APIs deprecadas/auto-attach Mockito permanecem e não foram escondidos.

### Evidência de segurança

Diretório local ignorado pelo Git:
`.validation/security/1796298547560-c91ae60a/`.
Relatório gerado em **2026-12-03T11:53:11.413Z** com Trivy **0.77.0**, fixado
por digest. `backend.json`, `frontend.json`, `postgres.json`, `scan-context.json`,
`db-metadata.json` e `gate.json` ficam juntos.

| Imagem | CRITICAL bruto | Não aplicável pela VEX | CRITICAL efetivo | HIGH bruto |
|---|---:|---:|---:|---:|
| Backend | 0 | 0 | 0 | 0 |
| Frontend | 0 | 0 | 0 | 13 |
| PostgreSQL | 1 | 1 | 0 | 39 |
| Total | **1** | **1** | **0** | **52** |

Há também LOW/MEDIUM e 1 UNKNOWN no PostgreSQL, visíveis nos JSONs.
`npm audit` zero não contradiz os findings da imagem Nginx/OS: são inventários
e ferramentas diferentes. O gate definido bloqueia CRITICAL, não certifica HIGH.

Imagens locais efetivamente escaneadas (linux/amd64):

- Backend: `sha256:48df42d4d8bd64ee3a821bf148eca99e2773dc1b6fda0bf7a863295c1d7ff282`.
- Frontend: `sha256:8e483431ffe31916632bcc8b37c6c8a006633e4140bf9397000a0c211797bb43`.
- PostgreSQL: `sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73`.

As imagens foram construídas localmente, sem push. Não há promessa de IDs idênticos
num rebuild futuro; o produtor liga cada relatório ao artefato dessa execução.

### VEX sem mudança de escopo

O gate bruto continua **FAIL** pelo `CVE-2025-68121 / GO-2026-4337`, `stdlib@v1.24.6`,
target `usr/local/bin/gosu`. O gate integrado classifica somente o artefato exato
**linux/amd64** aprovado na etapa 10, após conferir identidade, binário, camadas,
relatórios e prazo. Não foi aplicada exceção a Spring ou outra severidade/componente.

Alias **Verificador**, sem assinatura/verificação pessoal independente.
Validade original: **2027-01-01T20:47:13.229Z**, não renovada. Expiração, CVE adicional,
arm64 ou identidade divergente não herdam o PASS; exigem evidência/revisão apropriadas.
Os JSONs de evidência/aprovação e a política do gate não foram modificados pela migração.

## Limites e próximos passos

- Triar os **52 HIGH** das imagens em incremento próprio; não os ignorar nem
  ampliar a VEX para removê-los. Recomenda-se revisão independente de segurança.
- Revalidar a evidência antes de seu vencimento; não alterar datas para renovar.
- O adapter foi validado apenas com HTTP in-process. API OpenAI real/compatibilidade
  com modelo escolhido continua pendente de autorização específica e orçamento.
- Não houve chamadas pagas, alteração de volumes do usuário, deploy público,
  publicação de imagens, commit ou push. Projetos/volumes dos smokes foram removidos
  pelos respectivos scripts; Docker Engine permanece disponível para desenvolvimento.
- CI remoto novo permanece pendente da publicação autorizada das alterações.
  O run antigo não comprova esta migração; o PASS aqui é **local**.
