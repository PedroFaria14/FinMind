# Etapa 8 — correções compatíveis de Nginx, PostgreSQL e Tomcat

## Estado

Primeiro incremento de remediação concluído, **sem migrar Spring/Boot/AI**.
Validação funcional passou; o gate de segurança permanece **FAIL**.
As ocorrências críticas do scan caíram de **20 para 5**, sem exceções/supressões.
Isso não equivale a uma medição percentual de segurança ou aprovação de produção.

## Alterações aprovadas

| Componente | Antes | Depois |
|---|---|---|
| Nginx runtime | 1.28.3 / Alpine 3.23 | 1.30.8-alpine, digest fixado |
| PostgreSQL | 17.7-alpine | 17.12-alpine3.24, digest fixado |
| Tomcat embed (core/EL/WebSocket) | 10.1.55 | 10.1.59 |
| Spring Boot / Framework / AI | 3.5.16 / 6.2.19 / 1.1.8 | **Preservados** |
| Java / PostgreSQL major | 21 / 17 | **Preservados** |

Digests verificados nos manifests oficiais antes da alteração:

- Nginx: `sha256:8eb04fe3b385090e9aa02961f77398ad09b6bf33ab07f6669a5bb7acce22c0d3`.
- PostgreSQL: `sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73`.

Tomcat é alinhado pela propriedade `tomcat.version` do parent Boot, não por override
isolado de `tomcat-embed-core`. A árvore Maven confirmou core, EL e WebSocket em
10.1.59. Um teste de integração verifica a versão PostgreSQL real e o runtime Tomcat.

Arquivos afetados: Dockerfile frontend, ambos os Compose, `backend/pom.xml`,
`TestImages.java`, referências dos seis testes Testcontainers, `FoundationIT`,
novo smoke de atualização PostgreSQL, CI e documentação. Não houve mudança de
endpoints, OpenAPI, códigos de erro, regras financeiras ou migrations V1–V4.
A versão funcional do aplicativo continua 0.5.0.

## PostgreSQL — atualização sem tocar no banco do usuário

Ambos os Compose agora apontam para PostgreSQL 17.12. **Nenhum `up` foi executado
nos projetos/volumes reais `lumora` ou `lumora-app` durante a validação.** Alterar
o arquivo não altera sozinho um servidor já em execução.

**Antes de seu próximo `docker compose up` em um volume existente:** faça backup
lógico, confirme locale/collation/extensões e teste a atualização em uma cópia.
O próximo `up` passa a usar a imagem nova no volume correspondente, portanto não
deve ser tratado como operação sem impacto. Não use `down --volumes`, não apague
o diretório de dados e não faça baseline/repair Flyway para contornar problemas.

O histórico Flyway é fixado em `public` no Compose full-stack desde a etapa 6.
O modo JVM nativo mantém sua configuração anterior; em bancos nativos existentes,
confirme o schema real de `flyway_schema_history` antes de qualquer ajuste equivalente.
Não se moveu o histórico nem se alterou essa configuração nativa neste incremento.

Permanecer na major 17 evita a mudança de formato de dados de uma migração major,
mas não certifica todas as extensões, collations ou dados de um ambiente real.
Não faça downgrade automático do mesmo diretório após alterações no servidor novo;
planeje recuperação com backup verificado em ambiente separado.

### Smoke de atualização e restauração

Na raiz, com Node 24 e Docker disponíveis:

```powershell
node tools/postgres-upgrade-smoke.mjs
```

O script cria projeto, porta, senha/JWT e volume **descartáveis e exclusivos**.
O override da imagem anterior e o dump ficam em um diretório temporário próprio
sob `.validation/work/`; são removidos no `finally`, junto aos recursos daquele projeto.
Não exporta nem lê dados de containers/volumes do usuário.

Fluxo efetivamente verificado:

1. Sobe PostgreSQL 17.7 pelo digest original com o aplicativo atual em MOCK.
2. Registra usuário fictício, carteira, receita R$ 100 e confirma despesa R$ 45.
   Guarda IDs e checksums Flyway; valida saldo R$ 55 e um evento de auditoria.
3. Cria backup lógico com o `pg_dump` da versão anterior.
4. Para API/banco do projeto de teste e inicia PostgreSQL 17.12 com **o mesmo volume**.
5. Confirma a versão do servidor, identidade do volume, collation registrada versus
   real, checksums de migrations, saldo, dois lançamentos e auditoria preservados.
   O replay da confirmação mantém o mesmo ID e não duplica o lançamento.
6. Restaura o backup antigo com `pg_restore --exit-on-error` em outro banco
   descartável no servidor 17.12 e confere saldo, lançamentos, auditoria e Flyway.

Resultado: **PASS**, incluindo restauração real, não apenas existência do arquivo.
O script foi adicionado ao job de containers **antes** do scan crítico, para que
uma falha de atualização não seja escondida pelo bloqueio de segurança já conhecido.

### Testcontainers e digest

Os seis ITs usam `TestImages.POSTGRES`. Testcontainers 2.0.2 rejeitou inicialmente
a referência combinando `tag@digest`. A correção usa `DockerImageName` com a
referência oficial `postgres@sha256:...` e compatibilidade explícita com `postgres`.
O pinning não foi removido e nenhum teste foi ignorado. A suíte foi repetida com
sucesso, incluindo `SHOW server_version` retornando 17.12.

## Novo scan Trivy

Execução concluída em 2026-12-02, gate gerado às `19:34:09Z`:
`.validation/security/1796239813999-c6b32b15/`.
Scanner 0.77.0 e política da etapa 7 preservados. A base CVE tem o mesmo
`UpdatedAt` (`2026-12-02T12:55:38Z`) do scan anterior, permitindo comparação direta.

| Imagem | CRITICAL antes → depois | HIGH depois | MEDIUM depois | LOW depois | UNKNOWN depois |
|---|---:|---:|---:|---:|---:|
| Backend | 9 → **4** | 7 | 127 | 28 | 0 |
| Frontend/Nginx | 8 → **0** | 13 | 13 | 7 | 0 |
| PostgreSQL | 3 → **1** | 39 | 46 | 14 | 1 |
| Total crítico | **20 → 5** | | | | |

São ocorrências por pacote/imagem; não se deve interpretar a diferença como quinze
CVEs únicas ou afirmar que a imagem web está livre de todas as vulnerabilidades.
Nenhum finding foi omitido. O script ainda retorna exit code 1 e o CI não fica verde.

### Críticos restantes

- **Spring 6.2.19:** CVE-2026-47884 (MVC), CVE-2026-47890 (MVC e WebFlux) e
  CVE-2026-47892 (WebFlux): quatro ocorrências, ainda dependentes de triagem e
  correção compatível/migração coordenada.
- **gosu da imagem oficial PostgreSQL 17.12:** CVE-2025-68121 no Go stdlib
  **v1.24.6** do binário `usr/local/bin/gosu`. Atualizar o servidor PostgreSQL
  não recompilou esse helper. O scanner indica Go 1.24.13/1.25.7 ou posterior
  compatível, mas isso não autoriza trocar o entrypoint, remover o binário ou
  reconstruir um helper de privilégios sem uma decisão própria.

Não foram adicionados `.trivyignore`, `--ignore-unfixed`, downgrade de severidade
ou waiver. Um scan de inventário não prova exploração do app; a análise de alcance
dos achados condicionais continua pendente, como descrito na etapa 7.

## Regressão e conformidade

| Verificação | Resultado |
|---|---|
| Backend unitário/MVC/SDK local | 76 passaram |
| Integração PostgreSQL/HTTP, incluindo versões reais | 56 passaram |
| Angular | 81 passaram |
| Testes do gate | 10 passaram |
| Playwright contra produção Docker | 4 passaram |
| Total de testes de suíte | **227 passaram**, sem skips/retries |
| Smoke full-stack | PASS |
| Upgrade 17.7 → 17.12 e restore lógico | PASS |
| Novo scan das três imagens | **FAIL por 5 críticos** |

Smokes não são somados artificialmente ao total JUnit/Vitest/Node/Playwright.
E2E verificou captura WAV, edição antes do chat, confirmação explícita, MP3 e cleanup
com o Nginx novo. Dinheiro segue decimal exato e idempotência/auditoria permanecem
atômicas. SDK de IA continua sem logging de conteúdo. Só foram usados fixtures e MOCK.

## Próximos passos — fora deste incremento

1. Decidir tratamento do `gosu`: investigar uma imagem oficial corrigida ou preparar
   remediação/rebuild verificável do helper, com testes de permissões/volume e novo scan.
   Não é justificativa para ocultar o achado automaticamente.
2. Avaliar migração coordenada Boot/Framework/AI para corrigir Spring em versões OSS.
   A análise anterior identificou Boot 4.1.3/Framework 7.0.11/AI 2.0.2 como candidato
   por linha, não como conjunto já validado no aplicativo. Migração major requer
   aprovação própria e regressão de serialização, segurança, persistência e adapters.
3. Repetir scan e manter bloqueio até resolução/decisão formal dos achados restantes.

Sem chamadas pagas, backup de dados reais, alteração automática de volume do usuário,
commit, push, publicação de imagem ou deploy. Não há aprovação para produção.
