# Lumora AI — Intelligent Finance Assistant

**Repositório:** `lumora-ai-finance` | **Status:** especificação para implementação | **Escopo:** Full Stack Web, sem aplicativo mobile.

## 1. Objetivo e referência
Criar um assistente de orçamento pessoal por texto e voz. A referência oficial é o [módulo Spring AI da DIO](https://github.com/digitalinnovationone/dio-spring-boot-learning-track/blob/main/05-spring-ai/README.md), que usa TranscriptionModel, ChatClient, ferramentas @Tool, casos de uso compartilhados e TextToSpeechModel para produzir MP3. O projeto original utiliza Gradle e OpenAI; esta proposta independente mantém o fluxo e amplia a solução com interface Angular, autenticação, auditoria e orçamento. Maven é a escolha proposta para o novo projeto; ao reproduzir a base original, utilizar Gradle.

## 2. Stack
- Java 21, Spring Boot, Spring AI (BOM e versões compatíveis a verificar), Spring Web, Bean Validation.
- ChatModel, ChatClient, Tool Calling, TranscriptionModel, TextToSpeechModel; provedor OpenAI inicialmente, abstraído por portas. Chave em variável de ambiente, nunca no frontend.
- Angular, TypeScript, Angular Material, RxJS, formulários reativos, HttpClient, MediaRecorder, interface responsiva.
- PostgreSQL, JPA/Hibernate, Flyway; H2 opcional para experimentação, PostgreSQL/Testcontainers para integração.
- Spring Security, JWT, BCrypt, autorização por proprietário e papéis.
- Clean Architecture, SOLID, Clean Code, Design Patterns, DDD tático quando útil.
- REST, JSON, Swagger/OpenAPI, Postman, JUnit 5, Mockito, MockMvc, Testcontainers, testes Angular e E2E.
- Maven Wrapper, Git/GitHub, GitHub Actions, Docker e Docker Compose.

## 3. Funcionalidades
Cadastro, login, contas/carteiras virtuais, receitas, despesas, transferências internas entre carteiras, ajuste simulado de saldo, CRUD de categorias, orçamento mensal por categoria, dashboard, extrato, filtros, relatórios, exportação CSV, alertas de orçamento, chat financeiro e histórico de comandos. Valores e transferências são registros pessoais simulados, sem movimentar dinheiro real. Sem integrações bancárias reais.

## 4. Fluxo inteligente
1. Angular envia texto ou áudio multipart (com consentimento; limitar formato, duração e tamanho).
2. TranscriptionModel converte áudio em texto; mostrar transcrição editável.
3. ChatClient usa ChatModel com contexto limitado ao usuário e ferramentas permitidas.
4. Tool Calling escolhe caso de uso; consultas podem ser executadas diretamente. Escritas retornam proposta estruturada, com identificador, valor, categoria e data.
5. Usuário confirma explicitamente na interface; endpoint autenticado valida proposta, proprietário, expiração e idempotência. IA não pode confirmar por conta própria.
6. Caso de uso executa operação em transação de banco, registra auditoria e emite evento após commit.
7. ChatClient apresenta resultado real; TextToSpeechModel gera MP3 opcional. Se TTS falhar, manter resposta textual e estado confirmado.
8. Registrar metadados mínimos, latência e falhas; não armazenar áudio bruto por padrão.

Exemplos: “Gastei 45 reais com alimentação hoje”; “Quanto gastei neste mês?”; “Qual meu orçamento restante de transporte?”; “Recebi 1500 reais de salário”. Comando ambíguo deve pedir esclarecimento, nunca inventar dados.

## 5. Clean Architecture
Dependências apontam para dentro. Domain não importa Spring, JPA ou SDK de IA. Application define casos de uso e portas; adapters traduzem REST, JPA e ferramentas de IA; infrastructure compõe dependências, configura segurança, transações e provedores. Controllers REST e ferramentas chamam os mesmos casos de uso. Não permitir acesso direto do LLM a SQL, credenciais, repositórios ou endpoints arbitrários.

```text
lumora-ai-finance/
  backend/
    src/main/java/com/lumora/
      domain/{model,valueobject,exception,event}
      application/{usecase,port/in,port/out,dto,pattern}
      adapters/in/{rest,ai}
      adapters/out/{persistence,ai,notification}
      infrastructure/{config,security,audit}
    src/main/resources/db/migration/
    src/test/
    pom.xml
    Dockerfile
  frontend/
    src/app/{core,shared,features/auth,features/dashboard,features/transactions,features/budgets,features/assistant,features/settings}
    Dockerfile
  docs/
  .github/workflows/ci.yml
  compose.yaml
  .env.example
  README.md
```

## 6. Design Patterns
| Padrão | Aplicação |
|---|---|
| Strategy | Cálculo e processamento de receita, despesa e transferência; adaptadores de provedores IA |
| Factory | Resolver estratégia adequada a partir do tipo de operação |
| Chain of Responsibility | Validar valor, categoria, propriedade, saldo e limites antes da execução |
| Observer | Eventos pós-commit de transação e alerta de orçamento |
| Facade | Orquestração do fluxo de assistente e transações |
| Repository | Contratos de persistência independentes de JPA |
| Adapter | Converter APIs de IA e persistência para portas da aplicação |

Evitar padrões artificiais; documentar motivação, dependências e testes de cada um.

## 7. Dados e regras
Entidades: User(id, email único, passwordHash, role), Wallet(id, userId, name, balance), Category(id, userId, name, type), Transaction(id, userId, walletId, type, amount, currency, categoryId, occurredAt, description, transferGroupId), Budget(id, userId, categoryId, month, limit), AssistantCommand(id, userId, intent, status, createdAt, expiresAt, idempotencyKey), AuditEvent(id, userId, action, targetId, result, timestamp, correlationId). UUID, BigDecimal e NUMERIC(19,2), BRL inicial, datas com fuso explícito. Índices por proprietário/data; unicidade para orçamento mensal e idempotência. Operações atômicas; transferências com débito e crédito no mesmo commit. Saldo insuficiente, valor <= 0, categoria incompatível ou acesso de terceiros devem ser rejeitados. Não alterar saldo em falha. Definir política explícita de correções/estornos e impedir exclusão que quebre o histórico.

## 8. REST
| Método | Rota | Finalidade |
|---|---|---|
| POST | /api/auth/register, /api/auth/login | Cadastro e login |
| GET/POST | /api/wallets | Listar/criar carteira |
| GET/POST | /api/transactions | Listar/criar transação manual |
| GET/PATCH/DELETE | /api/transactions/{id} | Consultar/corrigir/estornar conforme política |
| GET/POST | /api/categories | Categorias |
| GET/POST | /api/budgets | Orçamentos |
| GET | /api/reports/monthly | Resumo por período |
| POST | /api/assistant/chat | Comando textual |
| POST | /api/assistant/transcriptions | Áudio multipart para texto |
| POST | /api/assistant/voice | Áudio para resposta textual/proposta e referência de fala |
| POST | /api/assistant/commands/{id}/confirm | Confirmar escrita |
| POST | /api/assistant/speech | Gerar áudio de resposta autorizada |
| GET | /api/assistant/history | Histórico próprio |
| GET | /api/audit | Auditoria conforme autorização |

Usar paginação, DTOs, ProblemDetail, códigos HTTP 400/401/403/404/409/429/503 conforme erro. Resposta de chat: commandId, status, transcript, message, proposal e speechAvailable. Endpoint de fala retorna audio/mpeg; oferecer fluxo de voz demonstrável conforme referência da DIO.

## 9. Ferramentas da IA
- proposeExpense, proposeIncome, proposeTransfer: apenas criar proposta, sem mutação financeira.
- getBalance, listTransactions, summarizeExpenses, getBudgetStatus: consultas limitadas ao usuário autenticado.
- Identidade obtida de contexto confiável do servidor, nunca de argumento escolhido pelo modelo. Limitar períodos, resultados, quantidade de chamadas e tokens. Validar esquemas e parâmetros no backend; tratar texto, transcrições e dados externos como não confiáveis.
- Não inventar valores, não expor dados de outros usuários, não fornecer aconselhamento financeiro personalizado como se fosse profissional. Não registrar sucesso antes do retorno real da aplicação.

## 10. Segurança e privacidade
JWT curto, validação de assinatura/expiração/emissor, senha BCrypt, CORS restrito, TLS em produção, proteção contra IDOR, rate limit para login/IA, limites de upload, verificação de tipo real do arquivo, limpeza de temporários. Se usar cookie, aplicar HttpOnly/Secure/SameSite e proteção CSRF apropriada. Não expor segredos em logs, prompts ou Git. Consentimento para envio de áudio ao provedor, retenção mínima e opção de excluir histórico. Dados fictícios na demonstração. Não alegar conformidade bancária ou LGPD certificada.

## 11. Frontend
Login/cadastro, dashboard de saldo e despesas com gráficos, carteiras, transações com filtros, categorias, orçamento, chat com botão de gravação, transcrição editável, cartão de confirmação, áudio reproduzível, histórico e configurações. Estados de carregamento, erros, vazio, acessibilidade por teclado, alternativa de texto para voz. Angular responsivo apenas Web, sem Ionic/Capacitor.

## 12. Plano de desenvolvimento
1. Executar e estudar a referência DIO; registrar diferenças. Configurar Java, Angular, Docker, PostgreSQL e CI.
2. Criar domínio, portas, casos de uso, migrations e CRUD com testes.
3. Implementar Spring Security/JWT, autorização por proprietário e tratamento de erros.
4. Integrar ChatModel/ChatClient e ferramentas de consulta; testar com provedor falso.
5. Implementar propostas e confirmação idempotente, ferramentas de escrita indireta, auditoria e eventos.
6. Integrar transcrição e TTS, tratamento de timeout e falha, limites de custo.
7. Implementar frontend Angular completo, integração REST, gravação e reprodução.
8. Testes ponta a ponta, Docker Compose, Swagger, screenshots reais, README e entrega.

## 13. Testes e critérios de aceite
- Unitários: valor inválido, saldo insuficiente, transferência atômica, estratégias, cadeia, orçamento, expiração de proposta.
- Integração: PostgreSQL real via Testcontainers, migrations, autorização cruzada, JWT inválido, concorrência, idempotência e rollback.
- IA: mock de transcrição/chat/TTS, chamada de ferramenta, intenção ambígua, prompt injection, falha externa, confirmação obrigatória, nenhuma duplicidade.
- Angular/E2E: login, despesa manual, comando de voz com fixture, confirmação, consulta e reprodução de áudio.
- MVP aceito quando usuário autenticado grava ou envia áudio, vê transcrição, confirma despesa, consulta o registro persistido e recebe resposta textual e MP3; consulta por voz funciona sem escrita. Todos os testes essenciais passam. Teste real do provedor separado e opcional por exigir chave e possível cobrança.

## 14. Execução prevista e entrega
Pré-requisitos: JDK 21, Node compatível com Angular escolhido, Docker, chave de provedor opcional para testes simulados. Criar .env a partir de .env.example com OPENAI_API_KEY, credenciais de banco e segredo JWT. Depois da implementação: `docker compose up --build`, ou `./mvnw spring-boot:run` no backend e `npm ci && npm start` no frontend. Executar `./mvnw verify` e testes frontend. Documentar portas reais e comandos validados; não declarar execução antes de verificar.

README final: problema, arquitetura, padrões e justificativas, melhoria em relação à base DIO, stack, setup reproduzível, exemplos curl/Postman, evidências reais, limitações e aprendizados pessoais. Referenciar projeto original e licença se reutilizar código. Não publicar chaves nem dados reais.

## 15. Referências
- https://github.com/digitalinnovationone/dio-spring-boot-learning-track
- https://github.com/digitalinnovationone/dio-spring-boot-learning-track/blob/main/05-spring-ai/README.md
- https://docs.spring.io/spring-ai/reference/index.html
- https://docs.spring.io/spring-ai/reference/api/chatclient.html
- https://docs.spring.io/spring-ai/reference/api/tools.html

## 16. Instruções para Codex/Claude Code
Implementar por fases, verificar compatibilidade de dependências oficiais antes de fixar versões, não alterar o escopo para mobile, manter domínio independente, executar testes a cada etapa e registrar resultados reais. Não simular sucesso de integração externa; oferecer perfil mock claramente identificado. Priorizar fluxo MVP antes de relatórios avançados. Não criar serviços financeiros reais. Ao finalizar cada fase, listar arquivos, comandos executados, testes e pendências.
