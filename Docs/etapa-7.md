# Etapa 7 — E2E versionado e gate de imagens

## Estado e decisão

**Atualização posterior:** a [etapa 8](etapa-8.md) atualizou Nginx, PostgreSQL 17 e
Tomcat. O novo scan reduziu vinte ocorrências críticas para cinco, mantendo FAIL.
As contagens abaixo registram o baseline da entrega 7, não o resultado atual.

**Automação implementada; fluxo funcional aprovado; gate de segurança FAIL.**
O scan deixou de depender do Docker Scout autenticado. Trivy concluiu a análise
das três imagens e encontrou **20 ocorrências CRITICAL**. O script retorna código
não-zero e o job de containers do CI fica bloqueado. Não há autorização de release,
certificação de segurança ou deploy implícito pelo fato de os E2E passarem.

Não houve alteração da stack de runtime, endpoints, catálogo de erros, banco ou
migrations nesta etapa. A remediação dos achados exige decisão separada. Não se
adicionou `.trivyignore`, `--ignore-unfixed`, waiver ou exclusão de dependências.

## Testes E2E reproduzíveis

Pré-requisitos: Node 24/npm 11, Docker Engine e Compose, espaço para build e navegador.
Na pasta `frontend/`:

```powershell
npm ci
npx --no-install playwright install chromium
npm run test:e2e
```

No Linux/CI, a instalação do navegador usa
`npx --no-install playwright install --with-deps chromium` para preparar dependências
do sistema. `@playwright/test` está fixado em **1.65.2**, somente em devDependencies.
Não é necessário configurar `.env`, JWT ou chave OpenAI para os E2E.

Opcionalmente, para testar o Google Chrome já instalado em vez do Chromium gerenciado:

```powershell
$env:LUMORA_E2E_CHANNEL = 'chrome'
npm run test:e2e
```

`tools/e2e.mjs` constrói e sobe o stack de produção em um projeto Compose aleatório,
com porta de loopback dinâmica, senha/JWT efêmeros e **MOCK forçado**, sem chave de
provedor. O processo filho recebe a URL; a configuração Playwright rejeita URL
externa. Ao terminar ou falhar, remove apenas os containers/volume daquele projeto.

Os testes não usam servidor Angular de desenvolvimento nem banco do usuário.
Requests do navegador para outras origens são bloqueados. Dados são fictícios.
Vídeo, traces e exportação de sessão estão desativados para não registrar JWTs em
artefatos de rede; screenshots de falha e relatório HTML podem conter os dados fictícios.

### Quatro cenários versionados

1. Cadastro/login pela interface, despesa manual de R$ 12,34, chave de idempotência,
   saldo exato R$ 87,66 e somente dois lançamentos contando a receita de fixture.
   Reload exige login novamente, pois a sessão permanece apenas em memória.
2. Captura de microfone **sintético** real do navegador, WAV PCM16 mono 16000 Hz,
   transcrição editada para R$ 12 antes de enviar, proposta sem alterar R$ 100,
   confirmação manual, playback MP3 sem autoplay e saldo final R$ 88. TTS 503
   interceptado não desfaz ou repete confirmação; replay mantém o mesmo lançamento.
3. Histórico de outro usuário não aparece; comando de terceiros e UUID ausente têm
   o mesmo 404 de fala. WAV falso é rejeitado localmente sem upload.
4. Tracks e object URLs são liberadas ao navegar e fazer logout durante gravação;
   layout em 1440/390/320 px e texto a 200%; nenhum token em local/sessionStorage.

Há um worker, zero retries e `forbidOnly` no CI. Assim, falhas não são convertidas
em sucesso por repetição e a suíte respeita os limites reais de cadastro atrás do
Nginx. Cada cenário tem usuário/dados próprios; não depende de valores financeiros
produzidos pelo cenário anterior. Todos verificam ausência de pageerrors.

Os mesmos quatro cenários passaram localmente em **Google Chrome e Chromium
gerenciado pelo Playwright**. São quatro testes lógicos, não oito novos testes.
Firefox/Safari, microfone físico e mobile real não foram certificados.

## Scanner sem login e sem Docker socket

Na raiz:

```powershell
node --test tools/image-scan-gate.test.mjs
node tools/image-scan.mjs
```

Trivy **0.77.0** está fixado por digest:
`sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36`.
O runner constrói imagens locais, exporta-as com `docker image save` e monta apenas
os arquivos de imagem em modo read-only. **Não monta o socket Docker, `.env`, banco
ou containers em execução com credenciais.** PostgreSQL é analisado pelo digest do
Compose. O processo host precisa administrar Docker; o scanner não recebe essa API.

São analisados pacotes de SO, bibliotecas Java e outros pacotes reconhecidos pelo
scanner, com inventário completo. O runner baixa as bases de vulnerabilidades e
Java anonimamente; precisa de internet e vários GiB livres. A base Java desta
execução tinha aproximadamente 962 MiB comprimidos. Cache e temporários ficam em
volumes Docker exclusivos, removidos no `finally`, assim como os arquivos `.tar`
gerados pela própria execução. Não há limpeza de volumes de dados do usuário.

O primeiro teste do scanner 0.69.3 falhou por espaço no tmpfs de 512 MiB durante o
download Java e foi registrado como **ERROR**, não PASS. O runner final usa scanner
0.77.0 verificado e volume temporário em disco. A cobertura Java não foi desativada.

### Política do gate

- Toda ocorrência **CRITICAL** bloqueia, mesmo sem versão corrigida indicada.
- HIGH/MEDIUM/LOW/UNKNOWN continuam visíveis nos relatórios. PASS do limiar crítico
  não significaria ausência de vulnerabilidades ou aprovação para produção.
- Erro de Docker, scanner, download, JSON, inventário ausente, target inválido ou
  relatório faltante não produz PASS. Falha de cleanup também faz o comando falhar.
- Trivy gera relatório completo com exit-code de coleta 0; **o runner não ignora
  findings**: avalia todos os relatórios e retorna 1 se o gate não for PASS.
- Dez testes Node exercitam sucesso, falhas de formato/inventário, severidades,
  achados críticos corrigíveis/não corrigíveis e bloqueio nas três imagens.

Relatórios ficam em `.validation/security/<execução>/`, ignorados pelo Git:
`backend.json`, `frontend.json`, `postgres.json`, `gate.json` e `db-metadata.json`.
`gate.json` contém IDs/arquitetura das imagens e identificação do scanner.
Para reaplicar a política a relatórios já coletados, sem novo download:

```powershell
node tools/image-scan-gate.mjs .validation/security/<execução>
```

Essa reavaliação **não atualiza a base** nem substitui um novo scan. Reportar PASS
a partir de dados antigos não certificaria a imagem atual.

## Resultado observado em 2026-12-02

Execução: `.validation/security/1796237070090-f9ed9cb6/`.
Gate gerado às `18:48:11Z`, base CVE atualizada às `12:55:38Z` no mesmo dia.

| Imagem | CRITICAL | HIGH | MEDIUM | LOW | UNKNOWN |
|---|---:|---:|---:|---:|---:|
| Backend | 9 | 8 | 128 | 28 | 0 |
| Frontend/Nginx | 8 | 91 | 123 | 107 | 2 |
| PostgreSQL | 3 | 83 | 78 | 46 | 1 |

São **ocorrências por pacote/imagem**, não vinte CVEs únicas: um mesmo CVE pode
aparecer em mais de um pacote e imagem. Os números mudam com novas bases e builds.

### Inventário crítico para remediação

| Componente instalado | Ocorrências | IDs reportados / correção indicada pelo scanner |
|---|---:|---|
| Tomcat embed 10.1.55 | 5 | CVE-2026-55276, 65182, 65637, 65905, 68525; patches indicados até 10.1.59 |
| Spring MVC/WebFlux 6.2.19 | 4 | CVE-2026-47884, 47890 (em dois pacotes), 47892; relatório indica 7.0.9 |
| Nginx 1.28.3-r1 | 5 | CVE-2026-113425, 121810, 123007, 123633, 97205; correção indicada 1.28.3-r8 |
| brotli-libs 1.2.0-r0 | 1 | CVE-2026-111497; correção indicada 1.2.1-r0 |
| libcrypto3/libssl3 3.5.5-r0 em web e PostgreSQL | 4 | CVE-2026-31789; correção indicada 3.5.6-r0 |
| stdlib Go v1.24.6 do gosu PostgreSQL | 1 | CVE-2025-68121; correções indicadas 1.24.13/1.25.7 ou posteriores compatíveis |

Findings do scanner não provam exploração do aplicativo. Por exemplo, os avisos
Spring mencionam XsltView, SSE com view fragments e endpoints funcionais; não foram
encontradas referências diretas a `XsltView`, `SseEmitter`, `RouterFunction` ou
`text/event-stream` no código Java principal. Isso **não** substitui análise de
aplicabilidade, prova de mitigação ou autorização de exceção. O gate continua FAIL.
Nenhum PoC adversarial ou auditoria independente foi executado nesta etapa.

### Próximo incremento proposto — requer aprovação

1. Triar os avisos nas fontes oficiais e verificar versões corrigidas disponíveis.
2. Atualizar bases/digests Nginx/Alpine/PostgreSQL mantendo a linha PostgreSQL 17
   quando compatível; validar persistência sem tocar no volume do usuário.
3. Avaliar patches Tomcat/Spring compatíveis com Spring Boot 3.5 e Spring AI 1.1.
   **Não** sobrescrever Spring 6 por Spring 7 isoladamente para satisfazer o scanner.
   Se for necessária mudança major, apresentar impacto/compatibilidade antes de aplicar.
4. Repetir suíte, E2E, smoke de containers e scan; manter bloqueio até resultado
   satisfatório ou decisão explícita e documentada sobre achados condicionais.

## CI e verificação final

- Job `e2e`: instala dependências do lockfile e Chromium pinado pelo Playwright,
  executa os quatro cenários contra produção em Docker e preserva HTML/screenshots.
- Job `containers`: smoke já existente, testes do gate e scan de todas as imagens.
  Os vinte críticos fazem esse job falhar, sem `continue-on-error` ou supressões.
- Relatórios são preservados mesmo na falha, por sete dias, com `upload-artifact`
  fixado por SHA verificado. Não há push de imagem ou deploy.
- O workflow foi validado localmente com actionlint; execução no GitHub depende de
  publicar o repositório. Não é uma alegação de workflow remoto aprovado.

Regressão: **76 backend + 55 integração PostgreSQL/HTTP + 81 Angular + 10 testes do
gate + 4 E2E = 226 testes funcionais/de política passaram**, sem retries/skips.
O scan não é incluído nesse total como teste aprovado: seu resultado é **FAIL**.
`npm audit` reportou 0 vulnerabilidades frontend; isso não cobre as CVEs do Nginx.

Sem chamadas pagas, alterações de API/erros/banco, upgrades de runtime, commit,
push ou deploy. O MVP segue apenas para estudo/demonstração local, com bloqueio de
qualidade de segurança aberto e sem alegação de prontidão para produção.
