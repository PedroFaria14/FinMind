# Etapa 10 — decisão VEX sob o alias Verificador

> Registro histórico desta etapa. A migração posterior removeu os bloqueios Spring
> do novo scan local; resultado atualizado em [etapa 11](etapa-11.md). A decisão e
> a validade da VEX abaixo não foram ampliadas.

## Estado

Decisão local aprovada pelo solicitante e registrada sob o alias **Verificador**.
O novo scan preserva **5 críticos brutos**, classifica **1 como não aplicável** e
mantém **4 críticos Spring bloqueantes**. O gate continua **FAIL**, sem release aprovado.

O alias foi escolhido pelo usuário para registrar a decisão. Não é conta, variável
de ambiente, autenticação GitHub ou assinatura. Não se verificou identidade pessoal,
não se atribuiu autoridade de fornecedor e nenhuma assinatura foi inventada.
A confiança é a do registro/configuração controlados no repositório, não uma
atestação criptográfica ou auditoria independente.

## Rascunho preservado e promoção

- O rascunho v1 em `Docs/security/vex/drafts/` permanece intacto e não consumível.
- `approved/gosu-cve-2025-68121.openvex.json`: mesmo ID lógico, versão 2,
  `not_affected` / `vulnerable_code_not_present`, autor/alias Verificador.
- `approved/gosu-cve-2025-68121.decision.json`: contexto das autorizações recebidas,
  alias fornecido e ausência explícita de assinatura/verificação de identidade.
  O registro não inventa uma citação mais específica do que as mensagens recebidas
  no contexto do plano já apresentado.
- `approved/gosu-cve-2025-68121.review.json`: escopo, hashes, revisão aprovada,
  referência à decisão e validade original. Evidência da etapa 9 não foi modificada.

**Validade não renovada:** até `2027-01-01T20:47:13.229Z`, 30 dias da coleta.
Hash detecta divergência; não autentica o revisor. Não é advisory oficial PostgreSQL/gosu.

## Único sujeito permitido

- CVE-2025-68121 / GO-2026-4337.
- `postgres:17.12-alpine3.24@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73`.
- **linux/amd64**, arquivo `/usr/local/bin/gosu`.
- SHA-256: `b1892636c281590f34bc63c1118f058cd9de66c4ea463772e3909672d8b302ac`.
- Finding Trivy: target relativo `usr/local/bin/gosu`, tipo `gobinary`, classe
  `lang-pkgs`, pacote `stdlib@v1.24.6`, purl e advisory Go correspondentes.

Go 1.24.6 continua na faixa vulnerável. A decisão se baseia na ausência dos símbolos
TLS vulneráveis nesse artefato, não numa correção da versão Go ou de toda a imagem.

## Integração sem ocultação

O gate bruto `tools/image-scan-gate.mjs` **não foi modificado**. O caminho novo
`tools/vex-policy.mjs` é chamado pelo produtor `tools/image-scan.mjs`:

1. Valida baseline/evidência originais e aprovação, sem ampliar escopo/validade.
2. Executa Trivy e grava os três JSONs brutos, sem `--vex`, ignorefile, filtros de
   severidade ou `--ignore-unfixed`.
3. Confere o binário em container descartável não-root, sem rede/pull ou mounts
   de dados, usando o **ID imutável da mesma imagem exportada**.
4. Vincula repo digest e RootFS DiffIDs reais à plataforma/camadas do relatório,
   evitando confundir digest do índice OCI com o ID interno de configuração Trivy.
5. Vincula os JSONs parseados por SHA-256 de sua serialização Node. É consistência
   interna, não uma assinatura ou canonicalização JCS.
6. Requer relatórios na janela do scan, verificação de artefato de até 5 minutos
   e execução iniciada após a decisão. Há tolerância de 2 minutos para relógios
   dos relatórios host/container. Contexto aparece em `scan-context.json`.
7. Classifica no máximo **uma ocorrência crítica** correspondente. Duplicatas,
   aprovação inválida/expirada ou sujeito divergente causam ERROR, sem fallback PASS.
   Findings não correspondentes continuam bloqueando.

O contexto é coletado pelo produtor de scan, não uma atestação assinada. A revisão
do próprio código e decisões no repo exige controles de acesso/review/branch protection.
Um hash guardado no mesmo repositório não protege de um ator que possa reescrever o gate.

### Saída verificável

- `backend.json`, `frontend.json`, `postgres.json`: inventário bruto intacto.
- `gate.json.images.*.counts` / `critical`: dados **brutos**.
- `effectiveCounts` / `effectiveCritical`: o que ainda bloqueia.
- `notAffected`: decisão, ID/versão VEX, alias, prazo e finding original completo.
- `totals`: `rawCritical`, `notAffected`, `effectiveCritical`.

O scan concluído está em `.validation/security/1796249145252-2480be2b/`:

| Imagem | CRITICAL bruto | Não aplicável aprovado | CRITICAL efetivo |
|---|---:|---:|---:|
| Backend | 4 | 0 | **4** |
| Frontend | 0 | 0 | 0 |
| PostgreSQL | 1 | 1 | 0 |
| Total | **5** | **1** | **4** |

Outras severidades permanecem visíveis. O processo retorna 1 por Spring; não se
afirma ausência de vulnerabilidades em PostgreSQL/web nem se silencia o bloqueio.

## Comandos

```powershell
# Validação documental offline; não é aprovação de release:
node tools/vex-policy.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs tools/vex-policy.test.mjs
# Identidade do sujeito atual, sem iniciar banco:
node tools/vex-policy.mjs --verify-artifact
# Scan completo: estado conhecido FAIL por quatro críticos efetivos:
node tools/image-scan.mjs
```

Sem artefato verificado, `VALID_LOCAL_APPROVAL` retorna
`eligibleForClassification=false`. Mesmo com identidade conferida, classificar
exige o contexto vinculado a relatórios novos; isso não é release PASS.
O CLI antigo `image-scan-gate.mjs <diretório>` permanece estrito/offline e mostra
cinco críticos brutos. Não reaplica uma verificação antiga como waiver.

## Testes e CI

**81 testes Node passaram**: 39 do rascunho, 10 do gate estrito e 32 novos da política,
sem skips/retries. Cobrem aprovação, integridade, datas, ausência de assinatura,
identidade real, camadas/relatórios, substituição/reuso de contexto, duplicatas,
findings fora de escopo e manutenção dos quatro bloqueios Spring.
O scan completo e a verificação real do binário também foram executados.

CI executa esses testes antes do scan e preserva os relatórios na falha. Não houve
workflow remoto novo, commit ou push nesta entrega. A execução antiga de `c0f63ee`
não muda; adotar este caminho no GitHub exige publicar todos os arquivos associados.
Mesmo após isso, o job continua vermelho até tratar Spring.

Não se reexecutou a suíte financeira inteira porque runtime/API/banco/dependências
da aplicação não mudaram. Não houve chamadas pagas, deploy, publicação de imagens,
`.trivyignore`, remoção de findings ou assinatura criada em nome do usuário.

## Próximo passo

Remediar Spring por análise de alcance/correção ou migração coordenada
Boot/Framework/AI, em incremento aprovado próprio. A autorização sob Verificador
não dispensa Spring, outros CVEs ou novas identidades, nem renova a evidência.
