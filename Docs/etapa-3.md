# Etapa 3 — Controle financeiro manual

## Escopo e contratos

Versão `0.3.0`, raiz `D:\Estudo_Pedro\java\Projetos\FinMind\FinMind`.

- Carteiras BRL: criação, listagem paginada e consulta do saldo.
- Categorias privadas de receita/despesa: criação e listagem paginada por tipo.
- Lançamentos manuais: receita, despesa, consulta individual e extrato com filtros.
- Escrita idempotente, proteção de concorrência e histórico sem mutações destrutivas.

`Docs/openapi.yaml` referencia `Docs/finance.openapi.yaml`. O catálogo existente foi
ampliado antes do código e permanece conferido por teste Java (códigos, status e chaves i18n).
Não há pasta `.agent/` neste projeto Java; foram seguidos a especificação existente,
os contratos aprovados e o formato `ProblemDetail`, sem introduzir envelope Go.

## Regras e fronteiras

`domain/finance` contém `Money`, carteiras, categorias, entradas imutáveis e falhas de regra.
Não importa Spring, HTTP, JDBC ou JPA. `FinanceService` orquestra as portas `FinanceStore`
e `FinanceUnitOfWork`; controllers apenas validam/traduzem HTTP e identidade.

```text
Angular → interceptor Bearer → Spring Security → FinanceController
  → identidade atual validada em AuthService
  → FinanceService → FinanceUnitOfWork
  → FinanceStore / JdbcFinanceStore → PostgreSQL
```

Foi usado JDBC parametrizado no adapter financeiro para tornar reserva de chave, locks e
SQL explícitos. Autenticação permanece com JPA. Ambos compartilham DataSource e o mesmo
gerenciador de transações; testes reais confirmam participação e rollback conjunto.
Não foi criada outra conexão independente nem movida regra de saldo para o controller.

### Valores

- `BigDecimal` e `NUMERIC(19,2)`; limite `99999999999999999.99`.
- Carteira começa em zero; qualquer saldo inicial é receita registrada no histórico.
- Valores de lançamentos estritamente positivos; no máximo duas casas decimais.
- API rejeita números JSON para `amount`, exigindo string decimal exata.
- Escala normalizada para duas casas, sem arredondar entradas com terceira casa.
- Frontend mantém strings; agrupamento e centavos são formatados sem conversão monetária para ponto flutuante.
- Receita que exceda a capacidade ou despesa que produza saldo negativo retorna `409`, sem efeito parcial.
- Nome/descrição são limitados, sem nulos ou Unicode malformado; texto é renderizado como texto no Angular.

### Propriedade e histórico

- JWT e papel `USER` exigidos em todas as rotas financeiras; identidade atual ainda precisa existir no banco.
- Toda query, reserva e lock recebe o proprietário confiável do servidor.
- Body não aceita `userId`, saldo inicial arbitrário ou outros campos extras.
- Recurso inexistente e recurso de outro usuário produzem o mesmo `404`.
- Categoria precisa pertencer ao usuário e ter o tipo do lançamento.
- Nomes iguais são permitidos, identificadores são distintos.
- Não há PATCH/DELETE, mudança de tipo, transferências, estornos ou ajustes nesta fase.
- Saldo é estado atual; datas de ocorrência são referências dos registros, não agendamentos.

## Migration V3 e integridade

V1/V2 preservadas. `V3__create_financial_core.sql` cria:

- `wallets`: FK de usuário, moeda BRL, saldo não negativo, índice proprietário/criação.
- `categories`: FK de usuário, tipo permitido e índices por proprietário/tipo/criação.
- `transactions`: valor positivo, FKs compostas que impedem ligar outro proprietário
  ou uma categoria de tipo incompatível, índices por proprietário/data/carteira/categoria.
- `transaction_requests`: chave única `(user_id, request_key)` e vínculo com o lançamento.

A FK da reserva para o lançamento é `DEFERRABLE INITIALLY DEFERRED`: permite reservar antes
da inserção, mas impede confirmar uma reserva sem resultado. A migration é aditiva;
não apaga dados existentes. Não executar rollback por remoção de histórico; corrigir por
novas migrations, com backup/validação antes de uma futura operação destrutiva.

## Escrita atômica e idempotência

Dentro de uma única transação READ COMMITTED, com timeout de 10 segundos:

1. Reservar a chave UUID com `INSERT ... ON CONFLICT DO NOTHING`.
2. Se já confirmada, consultar o lançamento anterior e comparar o payload normalizado.
3. Se nova, obter a carteira **do proprietário** com `SELECT ... FOR UPDATE`.
4. Validar categoria/tipo e calcular o novo saldo no domínio.
5. Atualizar saldo e inserir o lançamento imutável.
6. Confirmar a transação, incluindo a reserva e sua FK diferida.

O conflito único serializa duas requisições com a mesma chave, inclusive em carteiras diferentes.
O lock de linha serializa chaves diferentes sobre a mesma carteira. A ordem de aquisição
é sempre reserva → carteira, sem chamadas externas dentro da unidade de escrita.
Não há promessa de exactly-once global: a garantia é de efeito único para uma chave
confirmada, no escopo usuário + endpoint, enquanto o histórico/reserva existirem.

- Replay igual: mesmo lançamento, `201`, header `Idempotency-Replayed: true`, sem recalcular saldo.
- Payload diferente em chave confirmada: `TX_IDEMPOTENCY_CONFLICT`/`409`.
- Mesma chave por usuários diferentes: operações independentes.
- Falha de validação/saldo/escrita: rollback completo; chave não é consumida como sucesso.
- Sem TTL de reutilização nesta fase: a chave confirmada fica vinculada permanentemente ao histórico.

Comparação normaliza valor para duas casas, descrição com `strip` e instante para microssegundos,
coerente com a precisão PostgreSQL. Não usa hash de JSON ou igualdade de textos monetários brutos.

## Consultas

- `PageRequest`: página 0 a 1.000.000, tamanho 1 a 100; padrão 20.
- Resposta `{items, pagination: {page, size, totalItems, totalPages}}`.
- Leitura paginada em snapshot REPEATABLE READ, read-only, para itens/contagem consistentes.
- Extrato ordenado por ocorrência descendente e UUID descendente como desempate.
- Filtros de carteira/categoria/tipo e intervalo `[from, to)` com fuso explícito.
- Join único obtém nomes de carteira/categoria; não existe lookup por item da lista.
- Datas entre anos 0001 e 9999 UTC, serializadas como instantes; interface utiliza fuso do dispositivo.
- Paginação offset é deliberada para esta escala; páginas profundas devem ser reavaliadas com medição/cursor se o volume justificar.

## Interface

- `/wallets` e `/categories` compõem um catálogo compartilhado, sem duplicar lógica de formulário/lista.
- `/transactions` reúne novo lançamento e extrato filtrável.
- Seletores de recursos também têm paginação e preservam a seleção ao trocar de página.
- Alterar o tipo limpa a categoria anterior; requisições antigas de opções são canceladas.
- Feedback de carregamento, erro, vazio e sucesso; o sucesso só aparece após resposta validada.
- Envio duplicado em andamento é bloqueado; não há retry automático de POST.
- Uma operação mantém sua chave em memória para retries com o mesmo payload normalizado.
- **Limitação explícita:** sair da tela/recarregar perde essa chave local. Após resposta incerta,
  consultar o extrato antes de alterar os dados ou iniciar outra intenção.
- Mudanças de filtro não alteram o formulário financeiro; filtros são aplicados explicitamente.
- Filtros continuam ativos após gravar um lançamento, com aviso na confirmação.
- Guard Angular é conveniência de navegação, não substitui autorização no backend.

## Erros e observabilidade

Reutilizados `VALIDATION_ERROR`, `AUTH_UNAUTHENTICATED` e `AUTH_FORBIDDEN`.
Novos códigos catalogados: `WALLET_NOT_FOUND`, `CATEGORY_NOT_FOUND`, `TRANSACTION_NOT_FOUND`,
`WALLET_INSUFFICIENT_FUNDS`, `WALLET_BALANCE_LIMIT_EXCEEDED`, `TX_IDEMPOTENCY_CONFLICT`
e `FINANCE_DATABASE_UNAVAILABLE`.

Conectividade/timeout/transientes das rotas financeiras não são classificados como erro
de banco da autenticação. Erros `400` têm detalhes por campo, sem valores rejeitados.
Mensagens em português/inglês, logs JSON em inglês e correlação propagada.
Não são registrados nomes de carteira/categoria, descrições, valores, e-mails, tokens ou senhas.
Sem eventos assíncronos, notificações, Kafka ou outbox nesta entrega: não há esses efeitos para publicar.

## Validação

Automatizada:
- Centavos e limite máximo exatos; rejeição de escala/valor/tipo JSON inválidos.
- Receita/despesa, rollback após atualização de saldo e antes de inserir entrada.
- Duas despesas concorrentes sem saldo negativo.
- Mesma chave concorrente com payload igual ou diferente, sem duplicar efeito.
- Normalização de payload, retries após falha e chaves independentes entre usuários.
- FKs compostas, check de saldo e impossibilidade de confirmar reserva incompleta.
- Isolamento em consultas, filtros e escritas; paginação real de listas e extrato.
- Formulários, seletores, cancelamento de requests antigos, filtros e reutilização da chave no Angular.
- Regressão da autenticação, catálogo de erros e health checks.

Chrome com serviços reais, sem simular a persistência:
- Criar carteira/categorias, receber `5000.00`, gastar `45.00`, verificar saldo `4955.00`.
- Replay original não muda o saldo nem cria outra entrada.
- Despesa acima do saldo falha; duas despesas concorrentes de `4000.00` geram `201`/`409` e saldo `955.00`.
- `99999999999999999.99` renderizado como `R$ 99.999.999.999.999.999,99`, sem perder centavos.
- Outro usuário não lê carteira/entrada nem usa categoria alheia; listas não aceitam trocar o proprietário por query.
- Filtros, layouts 1440/390/320 px, texto ampliado em 200% e ausência de erros JS não tratados.
- Banco parado: `FINANCE_DATABASE_UNAVAILABLE`/`503`, liveness `200`, readiness `503`.
- Dados privados fictícios e credenciais dos testes ausentes dos logs.

Scripts e screenshots da inspeção são temporários em `.playwright-cli/`, ignorados pelo Git.
Não constituem suíte E2E permanente no CI. Serviços e volume de validação exclusivos são removidos ao final.

### Resultados finais executados

Windows, JDK 21.0.11, Node 24.18.0, npm 11.16.0 e Docker Engine 29.6.2:

| Verificação | Resultado |
|---|---|
| `backend/mvnw.cmd -B -Pintegration clean verify` | PASS — 33 testes unitários/MVC + 35 de integração, nenhum ignorado |
| `npm ci` no frontend | PASS — instalação pelo lockfile |
| `npm run build` | PASS — build de produção, aproximadamente 359 kB iniciais |
| `npm test -- --watch=false` | PASS — 46 testes em 13 arquivos |
| `npm audit --audit-level=high` | PASS — 0 vulnerabilidades reportadas nesta execução |
| Lint Redocly 2.12.0 do contrato principal e suas referências financeiras | PASS — somente avisos de licença ainda indefinida e endereço localhost |
| `docker compose config --quiet` | PASS com senha fictícia no ambiente |
| `actionlint -shellcheck= .github/workflows/ci.yml` | PASS — estrutura/expressões, sem análise ShellCheck |
| Inspeção Chrome com backend/PostgreSQL reais | PASS — fluxo financeiro, precisão, idempotência, concorrência, isolamento e indisponibilidade |

**Total: 114 testes automatizados passando**, além da inspeção funcional no navegador.
Um teste de regressão detectou perda visual da seleção ao trocar a página das opções;
o seletor foi corrigido e o teste permaneceu na suíte. A inspeção espera a navegação SPA
terminar antes de preencher formulários, sem atrasos arbitrários para esconder falhas.

Os processos e o volume do projeto Compose exclusivo de inspeção foram encerrados/removidos.
Nenhum banco preexistente, diretório `.git`, commit ou configuração de remote foi alterado.
O workflow foi validado localmente; não foi declarado executado no GitHub.

## Limites e próximos passos

Sem transferências, estornos, ajustes, exclusão, orçamentos, relatórios avançados ou IA.
Permanece aplicação local/educacional, não pronta para operação pública: gestão de chaves,
TLS, controles de abuso distribuídos, recuperação/validação de conta e auditoria de segurança
continuam pré-requisitos de produção. O histórico deve ser preservado ao evoluir estornos.
A próxima etapa do plano é o assistente por texto, reutilizando os casos de uso e sem
permitir que a IA confirme uma escrita por conta própria.
