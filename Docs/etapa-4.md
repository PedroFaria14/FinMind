# Etapa 4 — Assistente financeiro por texto

## Entrega e contratos

Versão `0.4.0`, na raiz consolidada `D:\Estudo_Pedro\java\Projetos\FinMind\FinMind`.
Sem pasta `.agent/`; contrato existente, catálogo `Docs/error-catalog.yaml` e `ProblemDetail` preservados.
O OpenAPI principal referencia `assistant.openapi.yaml`, definido antes da implementação.

- `POST /api/assistant/chat`: responde consulta, pede esclarecimento ou persiste proposta pendente; não altera saldo.
- `POST /api/assistant/commands/{id}/confirm`: confirmação explícita, revalidação, replay idempotente e auditoria.
- `GET /api/assistant/history`: histórico próprio paginado, modo atual e requisito de consentimento.

## Fluxo e fronteiras

```text
Angular /assistant → JWT e identidade atual → quota por usuário
  → validação de contexto e consentimento
  → AssistantInterpreter (fora de transação de banco)
      MOCK: exemplos determinísticos em português, sem LLM
      OPENAI: ChatClient / tool calling → captura de uma intenção
  → AssistantService valida a interpretação e executa consultas ou cria proposta
  → resposta com cartões e mensagens i18n geradas pelo servidor

Clique em Confirmar → lock do comando próprio → FinanceService.post
  → estado CONFIRMED + auditoria → commit conjunto → transactionId real
```

Domínio/aplicação não importam SDK de IA, HTTP ou JPA. OpenAI é adapter substituível.
As ferramentas capturam intenção, sem identidade, repositórios, SQL ou capability de confirmar.
Consultas e confirmação usam os mesmos casos de uso financeiros do REST manual.
O modelo não recebe resultados de saldo/extrato/resumos: fatos são consultados e exibidos pelo backend
após a interpretação. Prosa arbitrária do provedor não é usada como resultado financeiro.

## Ferramentas restritas

Allowlist: `getBalance`, `listTransactions`, `summarizeExpenses`, `proposeIncome`, `proposeExpense`.
`returnDirect` encerra a interação depois da captura; não há rodada adicional com fatos privados.
O gerenciador valida antes do dispatch/logging: uma chamada, nome conhecido, JSON com campos exatos,
sem duplicatas, argumentos textuais limitados, período/tipo permitidos. `userId`, confirmações,
chamadas paralelas, URLs e funções extras não são capacidades disponíveis.

`NoOpTemplateRenderer` trata chaves/JSON do usuário como texto, não como template.
Instruções de sistema são uma camada auxiliar, não a autorização. Owner vem do JWT validado.
Wallet/category IDs selecionados são revalidados como recursos próprios antes de contatar o provedor.

## Evidência, ambiguidade e datas

- Uma carteira selecionada é obrigatória para saldo/propostas; não é escolhido um default arbitrário.
- Categoria selecionada precisa corresponder ao tipo; sem seleção, nome exato e não ambíguo é resolvido com limite de 2 candidatos.
- Valor da proposta precisa corresponder a um único valor numérico positivo explícito no texto;
  datas ISO são removidas dessa busca, e negativos/exponentes não são reinterpretados como valores positivos.
- Dois verbos de ação óbvios nos exemplos portugueses geram esclarecimento, sem tentar executar múltiplas intenções.
- Data vem do seletor ou de `hoje`, `ontem` ou data ISO do texto, não de uma data inventada pelo modelo.
  Referências múltiplas sem seleção pedem esclarecimento.
- `Clock` + `ZoneId` validado resolvem o dia local. A ocorrência é o primeiro instante válido desse dia,
  sem inferir um horário real que o usuário não informou. O cartão mostra data e fuso.
- Consultas usam períodos limitados: hoje, ontem, mês atual, mês anterior ou últimos 30 dias.

Esses controles não provam interpretação perfeita de linguagem natural, negações ou comandos complexos.
O usuário deve revisar todos os campos; não existe escrita financeira por interpretação sem confirmação.
O perfil MOCK é deliberadamente limitado a exemplos, não uma IA geral nem um fallback silencioso de falha da OpenAI.

## Resumos exatos

FinanceService foi ampliado com consulta de categoria, resolução limitada por nome e agregado SQL de despesas.
O total usa SUM sobre todos os registros próprios no intervalo, não a primeira página e não aritmética do LLM.
`ExpenseSummary` é BigDecimal separado de `Money`: total histórico pode superar a capacidade de um saldo individual.
API mantém string decimal; frontend `formatTotal` suporta até 36 dígitos inteiros sem Number/parseFloat.
Listagens continuam limitadas a 20 itens e informam contagem total; o extrato oferece paginação completa.

## Persistência, estados e confirmação

Migration V4 aditiva, V1/V2/V3 preservadas:
- `assistant_commands`: usuário, intenção, status, modo, fuso, chave i18n, datas, proposta normalizada e transactionId.
- `assistant_audit_events`: comando/usuário/lançamento, ação CONFIRMED, correlação e instante; PK por comando evita duplicação.
- FKs compostas preservam propriedade; constraints impedem proposta incompleta ou confirmação sem vínculo financeiro.
- Sem coluna de prompt, mensagem livre, prosa externa ou snapshot de consultas.

Estados persistidos: ANSWERED, NEEDS_CLARIFICATION, PENDING e CONFIRMED.
EXPIRED é derivado para propostas PENDING cujo prazo de 600 segundos acabou.
Verificação de expiração ocorre no servidor depois de adquirir o lock do comando.

Confirmação executa em uma transação READ COMMITTED compartilhada:
1. SELECT FOR UPDATE com owner e ID do comando.
2. CONFIRMED retorna o resultado anterior, mesmo após o prazo original.
3. Consultas/esclarecimentos não são confirmáveis; proposta vencida retorna 409.
4. FinanceService.post revalida carteira, categoria, valor, saldo e usa ID do comando como chave de idempotência.
5. Atualização de estado e INSERT de auditoria fazem parte do mesmo commit do ledger/saldo/reserva.

Teste provoca falha real no INSERT de auditoria após o UPDATE de estado, verificando rollback de todos os efeitos.
Não há chamada ao provedor na confirmação. Indisponibilidade da IA não invalida uma proposta já persistida.
Confirmar duas vezes ou de forma concorrente não duplica lançamento nem auditoria.

Não há deduplicação global do chat: reenviar mensagem pode criar outra proposta. Use histórico antes de reenviar
após resposta incerta e nunca confirme propostas duplicadas sem revisão. A garantia é por comando confirmado.
Não há edição/cancelamento/exclusão de comandos nesta fase; histórico mínimo permanece retido.

## Limites, consentimento e logs

MOCK padrão. OPENAI exige modo, chave e modelo configurados no servidor e `providerConsent=true` por mensagem.
History fornece modo/consentimento antes de habilitar o formulário; o servidor exige o flag independentemente da UI.
Provedor recebe somente mensagem e definições de ferramentas; a mensagem pode conter informações financeiras.
`store:false` é solicitado, sem prometer retenção zero na infraestrutura do provedor.

- 2000 caracteres válidos, sem nulos/Unicode malformado.
- 10 solicitações por usuário/minuto, mapa limitado a 10.000 usuários; 429 com Retry-After.
- 2 workers padrão (máximo configurável 4), fila de capacidade zero, rejeição por saturação, deadline de 15 segundos.
- HTTP de conexão 5 segundos/leitura 10 segundos, saída máxima 512 tokens, uma ferramenta, nenhum retry automático.
- Nenhum lock/transação de banco é mantido durante a chamada externa.
- Limites locais, sem cota mensal, proteção distribuída ou garantia de custo/latência de produção.

Teste de resposta malformada revelou WARN do SDK que inclui o prompt completo. O prefixo
`org.springframework.ai` foi explicitamente configurado como OFF, protegido por teste de configuração.
O adapter usa handler que não lê/loga bodies de erro externos e traduz falhas sem mensagens sensíveis.
Não reativar SDK/HTTP body logging com dados reais. Logs próprios: modo, intenção/status, duração, código e correlação.

## Angular e privacidade

`features/assistant`: formulário, cartões de fatos/propostas e histórico paginado, com timeout e loading/erro/vazio/sucesso.
Saldo/total nunca são inventados pelo cliente. “Sim” é só mensagem, não evento de confirmação.
Botões são bloqueados durante a confirmação; só resposta CONFIRMED com ID coerente e transactionId válido mostra sucesso.
Histórico atualizado sincroniza propostas locais expiradas, preservando snapshots de consultas já exibidas.
Cartões mostram instante de processamento; consultas anteriores não são apresentadas como saldo atualizado automaticamente.

Consentimento é limpo depois de cada resposta bem-sucedida. As últimas 20 mensagens/respostas locais ficam apenas na tela,
sem envio como memória ao modelo. Sair/recarregar limpa essa conversa local; servidor mantém apenas metadados/propostas.
Uma política de retenção/exclusão e controles de privacidade de produção ainda precisam ser definidos antes de uso público.

## Validação e limitações

- Testes reais PostgreSQL: confirmação, replay, concorrência, expiração, insuficiência de saldo, tampering,
  recursos/comandos alheios, dados ambíguos, auditoria atômica, resumos além de uma página e do limite de saldo individual.
- SDK real com MockRestServiceServer em processo: codec e tool calling, JSON em texto, unknown/multiple/extra-argument tools,
  resposta sem choices, prosa falsa de execução e sanitização de erro. Nenhuma requisição foi para a nuvem.
- Unitários: fuso diferente de UTC, evidência de valor/data, consentimento antes do provider, saturação e timeout.
- UI: mock identificado, consentimento, proposta sem confirmação automática, cliques repetidos, expiração e falhas sem falso sucesso.
- Chrome com API/PostgreSQL reais e modo MOCK forçado: saldo 100 → proposta 45 sem mudança → “sim” sem mudança → clique confirma saldo 55;
  replay não duplica, resumo 45, histórico sem texto bruto, expiry 409, foreign 404, rate 429, banco indisponível 503.
- Layouts 1440/390/320 e texto ampliado em 200%; nenhuma exceção JS não tratada ou dado privado fictício nos logs.

**OPENAI real permanece sem validação contra a API externa.** Requer chave/modelo válidos, autorização e possível cobrança;
não foi simulado um sucesso real de LLM. Os testes Spring de integração forçam MOCK para não depender de variáveis do host.
Scripts/screenshots locais em `.playwright-cli/` são temporários, ignorados pelo Git e não uma suíte E2E de CI.

### Resultados finais executados

Windows, JDK 21.0.11, Node 24.18.0, npm 11.16.0 e Docker Engine 29.6.2:

| Verificação | Resultado |
|---|---|
| `backend/mvnw.cmd -B -Pintegration clean verify` | PASS — 50 testes unitários/MVC/SDK local + 46 de integração PostgreSQL, nenhum ignorado |
| `npm ci` no frontend | PASS — instalação pelo lockfile |
| `npm run build` | PASS — build de produção, aproximadamente 360 kB iniciais |
| `npm test -- --watch=false` | PASS — 57 testes em 15 arquivos |
| `npm audit --audit-level=high` | PASS — 0 vulnerabilidades reportadas nessa execução do frontend |
| Redocly 2.12.0 em `Docs/openapi.yaml` e referências | PASS — somente avisos de licença pendente e servidor localhost |
| `docker compose config --quiet` | PASS com senha fictícia no ambiente |
| `actionlint -shellcheck= .github/workflows/ci.yml` | PASS — estrutura/expressões, sem análise ShellCheck |
| Chrome, modo MOCK forçado, API e PostgreSQL reais | PASS — proposta/consulta/confirmação/replay/expiração/isolamento/quota/falha de banco |

**153 testes automatizados passando**, além da inspeção no navegador. Zero chamadas pagas.
Não equivale a uma auditoria de segurança, scan completo de dependências Java ou execução do CI no GitHub.

Regressões mantidas: argumento de owner extra, múltiplas ferramentas, resposta sem choices,
logging SDK desativado, valor/data inventados, saldo atualizado sem confirmar, auditoria real falhando
após UPDATE de estado, expiração sincronizada no cartão local e reset de formulário sem falso erro após sucesso.

Serviços e volume de inspeção exclusivos foram encerrados/removidos; nenhum banco preexistente,
diretório `.git`, commit ou configuração de remote foi alterado.

Sem voz, transcrição, TTS, transferências, orçamento ou aconselhamento profissional nesta entrega.
Permanece aplicação local/educacional. Recomenda-se auditoria de segurança e operação/retenção/TLS/keys/custos distribuídos
antes de exposição pública. A etapa 5 será o fluxo de voz, reutilizando a confirmação segura.
