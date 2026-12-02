# Etapa 6 — empacotamento Docker do MVP

## Entrega

Frontend Angular de produção, backend Java e PostgreSQL executados em containers,
com fluxo financeiro e voz MOCK verificados. A versão funcional continua `0.5.0`:
este incremento empacota o MVP existente, sem novos endpoints, códigos de erro,
regras financeiras ou migrations. OpenAPI e catálogo da etapa 5 permanecem válidos.

`compose.yaml` continua PostgreSQL-only para desenvolvimento nativo. O novo
`compose.app.yaml` é **independente**, não um override para combinar com o antigo.
Usa projeto/volume próprios; não migra nem compartilha automaticamente dados do
volume de desenvolvimento.

## Execução completa

Na raiz, com Docker Engine/Compose disponíveis:

1. Se ainda não tiver `.env`, copie `.env.example` para `.env`, substitua a senha
   PostgreSQL por uma senha exclusivamente local e mantenha esse arquivo fora do Git.
2. Gere um segredo JWT com pelo menos 32 bytes aleatórios. Exemplo PowerShell,
   usando Node se instalado, sem imprimir a chave:

   ```powershell
   $env:JWT_SECRET_BASE64 = node -e "process.stdout.write(require('node:crypto').randomBytes(32).toString('base64'))"
   docker compose -f compose.app.yaml up --build -d --wait
   ```

   Para operar sem Node/JDK no host, gere a chave com ferramenta criptográfica de
   sua confiança e configure `JWT_SECRET_BASE64` no `.env` local. Esse arquivo é
   lido pelo Compose, **não** pela JVM iniciada nativamente.
3. Abra **http://localhost:8088**. `WEB_PORT` altera somente essa porta de loopback.

`POSTGRES_PASSWORD` e `JWT_SECRET_BASE64` não têm fallback operacional e são exigidos
antes da inicialização. A primeira build precisa de internet para imagens,
Maven Wrapper/dependências e npm. Builds posteriores reutilizam cache.

Comandos de operação:

```powershell
docker compose -f compose.app.yaml ps
docker compose -f compose.app.yaml logs --tail 100 backend
docker compose -f compose.app.yaml stop
docker compose -f compose.app.yaml up -d --wait
docker compose -f compose.app.yaml down
```

`stop` e `down` preservam o volume `lumora-app_app_postgres_data`. Não use
`down --volumes` para operação normal: apagaria os dados desse projeto. A automação
de smoke usa exclusivamente um projeto aleatório criado por ela e pode limpar seu
próprio volume no `finally`. Nenhum volume de desenvolvimento foi removido.

Trocar a chave JWT invalida tokens anteriores. Trocar a senha em `.env` não muda
credenciais de um volume PostgreSQL já inicializado. Não publique o resultado de
`docker compose config`/`docker inspect`: configuração de runtime pode conter secrets.

## Estrutura e responsabilidade

```text
Navegador → 127.0.0.1:8088 → Nginx:8080 → backend:8080 → postgres:5432
                              Angular       Java         volume próprio
```

Somente o frontend publica porta no host. Banco e API não publicam portas.
PostgreSQL está em uma network `internal`; apenas o backend também a acessa.
Frontend/backend compartilham outra network. A configuração não expõe publicamente
o app nem habilita CORS permissivo.

| Arquivo | Responsabilidade |
|---|---|
| `backend/Dockerfile` | Build JDK/Wrapper; runtime JRE sem Maven, usuário 10001 |
| `backend/tools/HealthCheck.java` | Probe HTTP de readiness usando apenas o JRE |
| `frontend/Dockerfile` | Build Node/npm ci; runtime Nginx sem Node, usuário 101 |
| `backend/.dockerignore`, `frontend/.dockerignore` | Contextos por allowlist, sem `.env`, Git, caches, PEM ou chaves |
| `frontend/nginx/nginx.conf` | SPA, headers, saúde permitida e limite de upload |
| `frontend/nginx/proxy.conf` | Proxy sem retry automático/buffering de uploads; correlação e DNS Docker |
| `compose.app.yaml` | Networks, volume, secrets runtime, limites e health dependencies |
| `tools/container-smoke.mjs` | Build/runtime isolados verificáveis localmente e no CI |

Bases dos Dockerfiles e PostgreSQL full-stack são fixadas por digest. Manter uma
rotina de revisão/atualização desses digests; pinning não elimina CVEs. Build Java
validado com Temurin 21.0.13.1; a linha Java 21 do projeto foi preservada.
As imagens finais inspecionadas têm aproximadamente 157 MiB (API) e 25 MiB (web);
valores variam por plataforma e rebuild. Não contêm toolchain de build da aplicação.

## Health, proxy e persistência

- PostgreSQL usa `pg_isready` via TCP, evitando marcar pronto o servidor temporário
  de inicialização. Backend só inicia após banco saudável; frontend, após API saudável.
- Probe Java verifica `/actuator/health/readiness`, sem imprimir corpo/configuração.
- Health do Nginx verifica o HTML local. Não é um substituto para a readiness da API.
- Apenas `/actuator/health`, `/liveness` e `/readiness` são encaminhados. Outros
  caminhos Actuator retornam 404 no gateway.
- Rotas Angular diretas usam `index.html`; `/api` nunca recebe fallback da SPA.
  Assets ausentes retornam 404, não HTML com status 200.
- Proxy preserva status/ProblemDetail/binários, sem retry de POST. O resolvedor DNS
  Docker atualiza o endereço do backend após recriação.
- Upload de transcrição é limitado a 2.100.000 bytes por requisição no gateway;
  o arquivo continua limitado a 2.000.000 bytes/60 segundos no backend. Excesso no
  gateway reutiliza `ASSISTANT_AUDIO_TOO_LARGE`, mensagens pt/en e correlação.
- Histórico mínimo, saldo e lançamentos sobrevivem à recriação. Cache de fala é
  local ao processo e intencionalmente não sobrevive ao restart.

### Histórico do Flyway explícito

O smoke detectou uma falha na **segunda inicialização**: com usuário `lumora`, o
search_path padrão PostgreSQL (`"$user", public`) passou a escolher o schema
`lumora` depois que V1 o criou. Flyway procurou o histórico no schema errado.

O Compose novo define `SPRING_FLYWAY_DEFAULT_SCHEMA=public`, local usado pelo
histórico na primeira inicialização vazia. Migrations/domínio continuam em `lumora`.
Não se ativou `baselineOnMigrate`, não se alterou migration nem se apagou tabela.
O smoke recria o backend e verifica saldo/extrato para proteger essa regressão.

Para bancos nativos existentes, confirme onde está `flyway_schema_history` antes
de qualquer ajuste equivalente; não mova, exclua ou faça baseline automaticamente.
A configuração do modo nativo não foi alterada neste incremento.

## Segurança e limites

- Backend/web sem root, filesystem raiz read-only, `cap_drop: ALL`,
  `no-new-privileges` e tmpfs restrito para temporários.
- Limites de memória: API 768 MiB, Nginx 128 MiB, PostgreSQL 256 MiB. PostgreSQL
  preserva seu entrypoint oficial de inicialização e o diretório de dados gravável;
  as afirmações de read-only/capabilities removidas se aplicam aos serviços da aplicação.
- Contextos de build não recebem secrets. Chaves do provedor só chegam ao backend
  em runtime; nunca como `ARG`, imagem frontend ou JavaScript público.
- Variáveis de runtime podem ser vistas por quem administra Docker. Não é KMS/HSM
  ou secret manager e não há certificação de segurança/produção.
- Access log Nginx desabilitado para não registrar URLs com filtros pessoais;
  error log operacional permanece ativo. SDK de IA continua OFF.
- Rate limiting de autenticação continua usando IP da conexão: atrás do proxy,
  clientes compartilham o IP Nginx. Não habilitamos confiança irrestrita em
  `X-Forwarded-For`; uma implantação pública exige desenho de proxies confiáveis
  e limitação por cliente. Limites/cache da aplicação seguem locais ao processo.
- HTTPS público, gestão de secrets de produção, backup/restore automatizado,
  scanners de imagem, SBOM/assinatura e deploy são próximos trabalhos, não entregas implícitas.

**Scan de CVEs não concluído:** Docker Scout v1.23.1 está instalado, mas recusou a
análise local sem autenticação Docker Hub. Não se fez login, não se alteraram
credenciais e não se afirma ausência de CVEs nas imagens. O npm audit reportou
0 vulnerabilidades para dependências frontend; isso não substitui scan das imagens.

**Atualização posterior:** na [etapa 7](etapa-7.md), Trivy concluiu o scan sem login
Scout e encontrou vinte ocorrências críticas. O gate está FAIL; a limitação acima
registra o estado histórico da entrega 6, não o estado atual da análise de segurança.

## Validação e CI

Execute na raiz, com Node 24 e Docker disponíveis:

```powershell
node tools/container-smoke.mjs
```

O script usa Node nativo, sem dependência adicional; cria projeto/porta/segredos
efêmeros, força MOCK e remove só seus recursos. Verifica:

- Três serviços saudáveis, usuários não-root da aplicação, read-only e capabilities.
- Somente web no loopback, network do banco interna e nenhum secret efêmero em
  metadados/history das imagens. Não equivale a análise forense de todas as layers.
- SPA por deep link, API autenticada, correlação e Actuator restrito.
- Cadastro/login, transcrição sem escrita, proposta, confirmação/replay e MP3.
- Recurso de outro usuário como 404 e upload excessivo como 413 JSON.
- Persistência após recriar backend, atualização de DNS e descarte do cache de fala.
- Banco indisponível como 503 catalogado, nunca HTML da SPA.

CI agora tem job `containers`, dependente de backend/frontend/contratos. Executa
esse smoke em runner Linux, sem secrets OpenAI, push de imagem ou deploy.
O Dockerfile Java faz **empacotamento sem testes**; não é uma alegação de que a
build da imagem executa a suíte. Testes completos ficam nos jobs anteriores.
Execução do workflow no GitHub ainda depende da publicação do repositório.

Regressão local: **76 testes backend + 55 integração PostgreSQL/HTTP + 81 Angular =
212 testes passaram**, sem falhas/skips. Builds nativo e Docker, OpenAPI, Compose
e actionlint foram verificados. OpenAPI mantém avisos conhecidos de licença e localhost.

### Chrome contra os containers

Inspeção adicional com Angular **de produção** servido pelo Nginx, Java e PostgreSQL
todos em Docker, sem servidor Angular de desenvolvimento:

- Login por deep link; microfone sintético real do Chrome e WAV atravessando proxy.
- Transcrição editada para R$ 12; nenhum comando antes de enviar. Saldo R$ 100
  preservado na proposta, R$ 88 somente após confirmação explícita.
- MP3 decodificado e reproduzido, inicialmente pausado e com controles.
- Logout durante gravação encerra tracks e revoga URLs.
- Layouts 1440/390/320 px, texto a 200%, sem overflow horizontal ou pageerrors.

Artefatos locais ignorados: `.playwright-cli/phase6-result.json`,
`phase6-desktop.png`, `phase6-mobile.png`. Inspeção não é contada como novos testes
JUnit/Vitest. Não houve chamadas pagas, migrations, commit, push ou deploy público.
