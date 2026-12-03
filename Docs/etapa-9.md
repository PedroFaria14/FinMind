# Etapa 9 — rascunho VEX específico do gosu

## Entrega e limite

**Atualização posterior:** a [etapa 10](etapa-10.md) preservou esse rascunho e criou
uma versão aprovada sob o alias Verificador. O scan novo distingue 5 críticos brutos,
1 não aplicável aprovado e 4 Spring bloqueantes. Abaixo está o estado histórico da etapa 9.

Rascunho OpenVEX 0.2.0, metadados de revisão/validade, evidências essenciais e
validador com testes criados no projeto, prontos para versionamento pelo usuário.
**Nenhuma exceção foi aplicada. O gate continua FAIL por cinco críticos.**

O status OpenVEX é `under_investigation`; a proposta técnica `not_affected`, com
justificativa `vulnerable_code_not_present`, fica somente no sidecar pendente de
revisão. Essa separação evita que um consumidor genérico interprete um rascunho
sem assinatura/revisão como dispensa já aprovada. É um cuidado adicional dentro do
escopo aprovado, não uma alteração da conclusão técnica da triagem.

Nenhum endpoint, catálogo de erro, binário de runtime, imagem, configuração de banco,
volume, política Trivy, workflow ou código do gate foi alterado.
Não há migração Spring/Boot/AI, commit, push, deploy ou chamada paga nesta etapa.

## Identidade exata

- CVE-2025-68121 / GO-2026-4337.
- Imagem PostgreSQL 17.12-alpine3.24 pelo digest
  `sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73`.
- `/usr/local/bin/gosu`, gosu 1.20, Go 1.24.6, **linux/amd64**, CGO desativado.
- SHA-256 do binário:
  `b1892636c281590f34bc63c1118f058cd9de66c4ea463772e3909672d8b302ac`.
- Fonte correspondente ao tag 1.20, commit
  `29b939aa5bd4dc588af765b8248f6e39150d2565`.

Nada cobre outro gosu, digest, arquitetura, programas executados pelo helper ou
todos os componentes da imagem PostgreSQL. Não há ignore genérico do Go stdlib.

## Arquivos e fluxo

```text
Triagem existente em .validation/ (não foi executada novamente nesta etapa)
  → snapshot normalizado em Docs/security/evidence/
  → proposta/revisão pendente e validade em Docs/security/vex/drafts/*.review.json
  → OpenVEX conservador em *.openvex.json
  → tools/validate-vex.mjs verifica integridade, escopo, evidência e validade
  → VALID_DRAFT, gateEligible=false; nenhum finding é removido
```

O snapshot preserva a diferença entre finding de módulo e função alcançável.
`govulncheck v1.10.0`, usando Go 1.24.6 para a fonte, reconheceu o advisory em ambas
as análises e não encontrou pacote TLS importado ou símbolos TLS no binário.
Não foi usado o wrapper de exclusões upstream. Avisos em níveis de módulo/pacote
continuam registrados; não se afirma que a versão Go esteja corrigida.

Somente as evidências mínimas normalizadas e hashes das capturas foram trazidos
para o projeto. As capturas completas continuam ignoradas; hashes não constituem
assinatura/autenticação de autoria, e não houve reprodução byte a byte da build oficial.

## Comandos

Na raiz, sem Docker/rede para a validação offline:

```powershell
node tools/validate-vex.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs
```

Checagem opcional do artefato presente no Docker local, sem iniciar banco:

```powershell
node tools/validate-vex.mjs --verify-artifact
```

O CLI só valida consistência de um rascunho. `--for-gate` retorna 1, mesmo que ele
seja válido. Não há flag de aprovação, escrita de hashes ou renovação automática.

Prazo: 30 dias da coleta, até **2027-01-01T20:47:13.229Z**. A origem da janela é a
evidência, não a data de edição do documento. Expiração, outro sujeito ou mudança
da análise exigem nova coleta/revisão; o contrato restrito rejeita promoção informal.

## Verificação realizada

- **39 testes novos do validador + 10 testes existentes do gate = 49 passaram**,
  sem falhas ou skips na execução final.
- CLI offline retornou `VALID_DRAFT`, `reviewStatus=pending`, `gateEligible=false`.
- Checagem opcional conferiu a imagem atual no Compose, SO/arquitetura e SHA do
  binário por container descartável não-root, sem rede, pull ou binds de dados.
- Testes cobrem CVE/alias/contexto, múltiplas declarações, digest/hash/SO/arquitetura,
  bytes versus objeto parseado, integridade, datas/expiração no limite, tentativa
  de renovar evidência antiga, filtros, toolchain errada, símbolos ilegíveis,
  tentativa de aprovação e permanência do bloqueio crítico no gate existente.

Não se reexecutou a suíte financeira/voz ou um novo scan Trivy, pois arquivos de
runtime e configuração do scanner não mudaram. O último baseline funcional é o da
etapa 8; os cinco críticos registrados ali continuam bloqueados. Isso não deve ser
somado como uma nova execução integral de todos os testes do produto.

## Próximos passos

Revisão humana da proposta/autoria e decisão explícita antes de eventual promoção
e integração ao gate. O documento não está assinado e não autoriza uso operacional.
As quatro ocorrências críticas Spring continuam uma remediação separada, inclusive
se a não aplicabilidade do caso gosu vier a ser formalmente aprovada.

Guia completo de uso e limitações: [Docs/security/vex/README.md](security/vex/README.md).
