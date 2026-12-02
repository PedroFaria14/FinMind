# Etapa 1 — Fundação técnica

## Decisões

- Nome provisório: Lumora AI, seguindo a especificação existente.
- Java 21, Spring Boot 3.5.16 e BOM Spring AI 1.1.8: linha compatível com a base escolhida.
  A integração de modelos ficará para a fase do assistente; nenhum SDK é acionado nesta etapa.
- Angular/Material 22.3.0 com TypeScript 6 e Node 24.18.0, conforme matriz oficial.
- Monólito; domínio e aplicação independentes de frameworks. Pacotes reservados
  documentam as fronteiras sem adicionar entidades ou repositórios artificiais.
- PostgreSQL 17.7 e Testcontainers 2.0.2. Não foi introduzido H2.
- Maven Wrapper oficial do Apache, gerado pelo plugin 3.3.4 com Maven 3.9.11.
- Sem pasta `.agent/`, catálogo de erros ou dependência `int-go-lib` neste projeto Java.
  O contrato de erro é `ProblemDetail`, conforme a especificação e o escopo aprovado.

## Fluxo implementado

```text
Botão Verificar conexão
  → Home.checkConnection()
  → BackendHealth.check()
  → Angular HttpClient / proxy local
  → GET /actuator/health/readiness
  → readinessState + indicador de conexão PostgreSQL
  → resposta Actuator
  → validação do payload no frontend
  → estado disponível ou indisponível
```

Timeout HTTP de 5 segundos. Não existe polling, cache de saúde ou indicação de
sucesso antes de resposta válida. O componente cancela assinaturas ao ser destruído.

## Banco e migrations

`V1__create_application_schema.sql` reserva o schema `lumora`, ainda sem tabelas
financeiras. A tabela de controle `flyway_schema_history` fica no schema padrão
da conexão (`public` neste ambiente). JPA está configurado para o schema `lumora`.
Flyway aplica e valida migrations; Hibernate somente valida o modelo.

DDL aditivo, sem backfill ou alterações destrutivas. Não executar remoção do schema
como rollback automático; preservar o banco e corrigir por nova migration em etapas futuras.

## Segurança e observabilidade

- Servidores e porta do banco limitados ao loopback no desenvolvimento.
- Segredos obrigatórios por ambiente; sem senha padrão no backend.
- Nenhuma configuração CORS permissiva; integração local por proxy.
- Apenas health exposto, sem detalhes internos de componentes.
- Locale `pt-BR` por padrão; inglês por `Accept-Language`.
- `X-Correlation-ID` aceita até 64 caracteres alfanuméricos, `.`, `_` ou `-`;
  valores inválidos/ausentes são substituídos por UUID e o contexto MDC é limpo.
- Logs JSON ECS, mensagens da aplicação em inglês e erros inesperados sem
  registrar mensagens de exceção potencialmente sensíveis.
- Sem JWT, autorização ou proteção de endpoints financeiros: ainda não existem.
- A validação de dependências do frontend não equivale a auditoria completa de segurança.

## Integração contínua

Três jobs independentes:

1. Backend: Java 21 e `sh ./mvnw -B -Pintegration verify`, incluindo PostgreSQL descartável.
2. Frontend: `npm ci`, build de produção, testes sem watch e auditoria npm de severidade alta.
3. Contratos: lint OpenAPI e validação Compose com senha fictícia exclusiva do job.

Actions fixadas por SHA consultado nos repositórios oficiais. Permissão mínima
`contents: read`. Não há publicação de imagens, deploy ou uso de secrets de produção.
Execução real no GitHub ainda depende de repositório remoto; os comandos foram validados localmente.

## Validação funcional no navegador

Chrome headless, integração real `frontend → proxy → API → PostgreSQL`:

- Estado inicial não presume disponibilidade.
- Verificação real com banco disponível.
- Banco parado: liveness `200`, readiness `503`, frontend informa indisponibilidade.
- Navegação pelo link de pular para o conteúdo via Tab/Enter.
- Layouts de 1440, 390 e 320 px sem rolagem horizontal.
- Texto ampliado em 200%; quebra de palavras ajustada após validação.
- Nenhuma exceção JavaScript não tratada nos dois cenários.

Screenshots temporárias em `.playwright-cli/`, ignoradas pelo Git. A automação
desta inspeção foi temporária, não uma suíte E2E permanente nem uma etapa do CI.

## Resultado dos comandos executados

Validação local em Windows, Java 21.0.11, Node 24.18.0, npm 11.16.0 e Docker Engine 29.6.2:

| Comando | Resultado |
|---|---|
| `backend/mvnw.cmd -B -Pintegration clean verify` | PASS — 7 testes MVC + 5 de integração, nenhum ignorado |
| `npm ci` em `frontend/` | PASS — instalação a partir do lockfile |
| `npm run build` em `frontend/` | PASS — build de produção, aproximadamente 249 kB iniciais |
| `npm test -- --watch=false` em `frontend/` | PASS — 8 testes em 3 arquivos |
| `npm audit --audit-level=high` em `frontend/` | PASS — 0 vulnerabilidades reportadas nessa execução |
| `npx --yes @redocly/cli@2.12.0 lint Docs/openapi.yaml` | PASS — 2 avisos não bloqueantes descritos abaixo |
| `docker compose config --quiet` com senha fictícia no ambiente | PASS |
| `actionlint -shellcheck= .github/workflows/ci.yml` | PASS — estrutura e expressões do workflow; sem análise ShellCheck |
| `docker compose -p lumora-phase1-validation up -d --wait postgres` | PASS — serviço saudável |

Os servidores temporários foram encerrados e o projeto Compose de validação,
incluindo seu volume descartável, foi removido. Nenhum banco preexistente foi apagado.
Docker Desktop foi iniciado para os testes e permanece disponível.
Nenhum repositório Git, commit ou conexão OpenAI foi criado.

## Pendências deliberadas

- Definir nome definitivo e licença.
- Autenticação, tabelas de domínio e endpoints financeiros na próxima etapa aprovada.
- Integração real de Spring AI, transcrição e fala em suas fases próprias.
- Swagger UI, Dockerfiles e Compose full-stack não fazem parte desta entrega.
- Não foi declarado que o exemplo DIO foi executado: foi consultado como referência.
- Lint OpenAPI mantém avisos de licença ausente e endereço localhost, compatíveis
  com o estágio local. Não foi inventado domínio público nem licença para eliminá-los.
