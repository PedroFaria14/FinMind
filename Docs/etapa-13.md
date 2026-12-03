# Etapa 13 — indisponibilidade PostgreSQL encapsulada por JPA

## Falha confirmada no CI

Run [47107286425](https://github.com/PedroFaria14/FinMind/actions/runs/47107286425),
SHA `9e1313d`: backend, frontend, contratos e E2E passaram. O job `containers`
falhou no smoke, linha 108: **500 recebido, 503 esperado**. O scan remoto foi
ignorado por dependência desse passo; aquele run não aprovou a segurança remota.

O smoke para seu próprio PostgreSQL descartável e chama o histórico do assistente.
Uma conexão já existente recebeu **SQLSTATE 57P01**, desligamento administrativo.
Hibernate encapsulou a SQLException em `GenericJDBCException` e Spring em
`JpaSystemException`. O advice só reconhecia outros tipos de indisponibilidade,
então esse caminho caiu no handler genérico 500.

O caminho varia conforme a falha apareça numa conexão existente ou na abertura
de outra; a suíte agora cobre o encapsulamento de forma determinística. Não se
atribuiu a falha ao cadastro, ao Nginx ou à VEX, nem se alterou o smoke para aceitar 500.

## Correção restrita

- `ApiExceptionHandler.java`: handler específico de `JpaSystemException` percorre
  até 32 causas e examina somente `SQLException.getSQLState()`.
- Classe SQLSTATE **08xxx** ou códigos PostgreSQL **57P01, 57P02 e 57P03** são
  encaminhados ao handler de indisponibilidade já existente.
- A rota determina `ASSISTANT_DATABASE_UNAVAILABLE`, `FINANCE_DATABASE_UNAVAILABLE`
  ou `AUTH_DATABASE_UNAVAILABLE`, todos **503** e já presentes no catálogo.
- Falha JDBC transacional tipada (`TransactionException` com causa `SQLException`
  sem estado) também é falha de recurso **503**: o rollback pode substituir a
  exceção original de conexão por esse encapsulamento, como comprovado abaixo.
- Demais estados conhecidos, ausência de causa SQL e exceção JPA genérica com
  SQLSTATE ausente continuam no tratamento **500**. Não se classifica por
  texto da exceção nem se converte todo erro JPA em indisponibilidade.
- Mantidos ProblemDetail, i18n, correlação e sanitização: a resposta não recebe
  SQL, senha, stack ou mensagem interna.

Sem novo endpoint, alteração OpenAPI, código de erro, migration, retry, dependência
ou mudança financeira. **503 não garante que uma escrita anterior não tenha sido
confirmada**: idempotência e consulta ao estado continuam obrigatórias antes de retry.
O limite de travessia evita laços ilimitados em cadeias excepcionais malformadas.

## Regressão e verificação local

`ApiExceptionHandlerTest` constrói a cadeia real de tipos Spring/Hibernate/JDBC:

- 9 estados de conexão/indisponibilidade, cada um nas rotas de assistente,
  finanças e autenticação, verificando 503/código do domínio/ProblemDetail/correlação;
- estados de integridade, sintaxe, autenticação SQL, cancelamento, erro interno,
  estado incompleto/não coberto, null e vazio, que devem continuar 500;
- exceção JPA sem causa SQL contendo `57P01` apenas na mensagem, ainda 500;
- verificações de ausência de mensagens e SQL fictícios na resposta.

**Prove-It:** antes do patch de produção, 28 testes MVC executados, com os 9 casos
positivos falhando por `503 esperado / 500 recebido`. Os negativos passaram.
Após o patch, os mesmos 28 passaram sem mudar suas expectativas.

Primeiro incremento (`3cf5f9e`): `mvnw.cmd -B -Pintegration clean verify`,
**106 unitários + 56 IT PostgreSQL**,
sem falhas, erros ou skips. `node tools/container-smoke.mjs`: **PASS**, incluindo
parada real do banco, resposta 503 e código `ASSISTANT_DATABASE_UNAVAILABLE`.
Não se reexecutou localmente o frontend nem um novo scan para este pequeno patch;
o novo workflow publicado executará todas as suítes e o scan do novo artefato.

### Refinamento após o segundo run remoto

O run [47113116298](https://github.com/PedroFaria14/FinMind/actions/runs/47113116298)
do commit `3cf5f9e` ainda falhou no mesmo smoke. Portanto, a correção apenas por
SQLSTATE não foi suficiente, apesar das regressões unitárias e smoke local verdes.

Foi adicionada `DatabaseOutageIT`, com PostgreSQL real descartável. Um spy na borda
DataSource retorna a conexão real e permite encerrar **somente o backend PID dessa
conexão**, usando `pg_terminate_backend`, imediatamente antes do primeiro prepare.
Não se mockam a SQLException, o repository, a transação ou a consulta JPA. O banco
continua ativo, permitindo verificar também que o pool se recupera na chamada seguinte.

Esse teste reproduziu determinísticamente **500 em vez de 503**, revelando a cadeia
efetiva recebida pelo advice:

```text
JpaSystemException → Hibernate TransactionException → SQLException[SQLState=null]
```

A SQLException original com 57P01 aparece no log da consulta, mas o rollback de
Hibernate/Hikari sobre a conexão encerrada a substitui antes do advice. O segundo
ajuste reconhece essa falha JDBC transacional tipada como falha de recurso, sem
analisar mensagens. Uma SQLException genérica sem estado, fora desse contexto,
continua 500, assim como estados conhecidos de integridade/sintaxe/autenticação.

Após o refinamento, build limpo completo passou com **113 unitários + 57 IT**.
O novo teste real verifica 503/código sanitizado e uma consulta autenticada posterior
com 200; não usa retry, espera artificial ou alteração do smoke para aceitar 500.
Há ainda 7 casos MVC adicionais para falha transacional sem estado e estados
conhecidos que devem continuar 500. São 35 testes MVC ao todo.

## Publicação e limites

Commit corretivo autorizado, seguido de push e acompanhamento do run do novo SHA.
O resultado desse run deve ser consultado no GitHub, sem reaproveitar PASS local
ou atribuí-lo ao run anterior que falhou. Nenhum gate foi afrouxado.

VEX permanece intacta, com a mesma evidência/escopo e validade até
`2027-01-01T20:47:13.229Z`. Os 52 HIGH da triagem anterior não foram corrigidos nem
dispensados por este patch. Sem chamada paga OpenAI, deploy, publicação de imagens
ou acesso aos volumes do usuário.
