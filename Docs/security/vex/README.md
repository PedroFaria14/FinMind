# VEX do gosu — rascunho preservado e decisão local aprovada

> **Histórico, não utilizado pelo scan ativo desde a etapa 15.** As imagens foram
> efetivamente corrigidas e o novo gate bloqueia HIGH/CRITICAL brutos, sem consumir
> VEX. Os JSONs, hashes e prazo abaixo permanecem intactos para rastreabilidade.
> Estado atual: [etapa 15](../../etapa-15.md).

## Estado histórico da aprovação

O solicitante aprovou a integração específica e escolheu **Verificador** como alias.
A versão 2 está em `approved/`, com decisão/revisão próprias, sem assinatura ou
verificação independente de identidade. O rascunho descrito abaixo permanece
intacto como histórico e continua não sendo consumível pelo gate.

Na etapa 10, `tools/vex-policy.mjs` validava a decisão e a integrava ao scan com identidade real do
binário, camadas/relatórios vinculados e validade original. **Scan histórico,
03/12/2026: PASS, 1 crítico bruto, 1 não aplicável aprovado e 0 críticos efetivos.**
Os quatro críticos Spring da etapa 10 deixaram de aparecer após a migração da
[etapa 11](../../etapa-11.md), sem ampliação da VEX. HIGH continuam visíveis.
Ver [etapa 10](../../etapa-10.md) para detalhes e limites de confiança da decisão.

```powershell
node tools/vex-policy.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs tools/vex-policy.test.mjs
node tools/image-scan.mjs
```

Nenhum JSON bruto é filtrado. O gate bruto permanece FAIL pelo finding gosu;
o scan integrado retornou exit code 0 usando apenas a decisão exata vigente.
Expiração, identidade divergente ou novos críticos continuam bloqueando.

## Guia do rascunho (preservado)

## Escopo

O conjunto `drafts/` contém um **rascunho**, não uma dispensa ativa nem advisory oficial do
fornecedor PostgreSQL/gosu. Somente CVE-2025-68121 / GO-2026-4337 no arquivo
`/usr/local/bin/gosu` da imagem PostgreSQL indicada, **linux/amd64**, foi avaliado.
Não há declaração sobre todos os componentes PostgreSQL, Go 1.24.6 ou outra arquitetura.

| Arquivo | Função |
|---|---|
| `drafts/gosu-cve-2025-68121.openvex.json` | Documento OpenVEX 0.2.0, status conservador `under_investigation` |
| `drafts/gosu-cve-2025-68121.review.json` | Revisão pendente, proposta `not_affected`, escopo exato, hashes e validade |
| `../evidence/gosu-cve-2025-68121.json` | Snapshot mínimo e normalizado da análise já executada |
| `../../../tools/validate-vex.mjs` | Validador de contrato local e, opcionalmente, identidade do artefato atual |

O autor identifica um rascunho assistido por IA do projeto. Não há revisor,
assinatura, referência de aprovação ou autorização atribuída a uma pessoa sem consentimento.

## Por que `under_investigation`?

As evidências técnicas sustentam a proposta de não aplicabilidade por ausência do
código vulnerável de `crypto/tls`. Porém, um consumidor OpenVEX genérico pode
ignorar metadados externos de revisão e aplicar `not_affected` imediatamente.
Por isso o rascunho intercambiável permanece **`under_investigation`**; a versão
aprovada da etapa 10 está separada em `approved/`.

`not_affected` / `vulnerable_code_not_present` aparecem somente como **proposta** no
arquivo de revisão, que não é um documento OpenVEX para scanner. Não se usou
`component_not_present`: o Go stdlib existe no artefato; a evidência é que os
símbolos TLS vulneráveis não estão presentes nesse binário específico.

Não forneça esse material ao Trivy como exceção, não copie-o para `.trivyignore`
e não altere status/assinatura para deixar o CI verde. A versão do Go continua
na faixa vulnerável, e o achado de inventário continua visível.

## Validação

Na raiz, somente Node 24 é necessário para a checagem offline:

```powershell
node tools/validate-vex.mjs
node --test tools/validate-vex.test.mjs tools/image-scan-gate.test.mjs
```

Saída esperada enquanto a evidência estiver vigente: `VALID_DRAFT`, revisão
`pending`, `gateEligible=false`. Exit code 0 significa **consistência do rascunho**,
nunca aprovação de segurança. O validador não é um parser JSON-LD completo,
validador OpenVEX universal ou verificador de assinatura. Ele não acessa a URL de
`@context` e não requer rede/Docker para a checagem offline.

Para conferir também o sujeito atual da configuração full-stack, com a imagem já
presente no Docker local:

```powershell
node tools/validate-vex.mjs --verify-artifact
```

Isso compara a imagem do Compose, SO/arquitetura e SHA-256 do arquivo em container
descartável não-root, sem rede, sem pull e sem mounts de dados do usuário.
Não inicia PostgreSQL, não altera imagens e não refaz o govulncheck ou a análise
de alcance. A validade original da evidência não é renovada.

Qualquer tentativa de consumo como gate é explicitamente recusada:

```powershell
node tools/validate-vex.mjs --for-gate
# Exit code 1. O rascunho não autoriza exceções.
```

O validador rejeita identidade divergente, outro CVE/alias, múltiplas declarações,
campo de aprovação inventado, falta de evidência, filtro de exclusão, origem sem
verificação, símbolos ilegíveis, TLS presente, alteração de bytes sem hash
correspondente e validade vencida. Alterar documento/evidência e os hashes ao mesmo
tempo tampouco permite ampliar o escopo fixo ou transformar a revisão em aprovação.

## Integridade, validade e limites

- Hashes do documento e snapshot são vinculados no sidecar; `.gitattributes` local
  mantém LF em JSON para evitar mudanças de bytes no checkout Windows/Linux.
- A imagem é identificada pelo digest OCI e purl com arquitetura; o hash declarado
  do produto é o digest do manifest, **não** o SHA de um arquivo `.tar` exportado.
- O subcomponente e o sidecar vinculam o hash do binário e o caminho analisado.
- A validade vai da coleta em **2026-12-02T20:47:13.229Z** até
  **2027-01-01T20:47:13.229Z**, exatamente 30 dias. No instante limite, o CLI rejeita.
- Datas de emissão novas não renovam a análise. Alterar digest, arquitetura, binário,
  advisory ou toolchain requer nova evidência e nova revisão, não edição cosmética.
- Vigência/revisão são regras locais do sidecar, **não campos padronizados OpenVEX**.
- Hashes detectam divergências, mas não autenticam o autor nem substituem assinatura,
  auditoria independente ou revisão humana. É um snapshot normalizado, não evidência
  de uma nova execução nem reprodução byte a byte da build do fornecedor.
- Os hashes das capturas completas permitem conferência local se `.validation/`
  ainda existir; essas capturas não são necessárias para rodar os testes offline
  em outro checkout. O resumo não prova sozinho a autenticidade das capturas ausentes.
- Testes usam relógio fixo para cobrir as regras. A vigência atual deve ser avaliada
  pelo CLI com relógio real; teste unitário passando não aprova uma declaração expirada.

## Resultado atual do gate

Na entrega do rascunho (etapa 9), não havia integração ao gate. A etapa 10 adicionou
o caminho de decisão aprovada descrito no início deste guia. O **rascunho em si**
continua pendente, imutável e recusado por `validate-vex.mjs --for-gate`.
O scan da etapa 10 contou cinco críticos, com quatro Spring bloqueantes. O scan
da etapa 11 conta somente o crítico gosu, classificado pela mesma decisão, sem
alterar evidências/validade. Nenhuma imagem foi modificada pela decisão VEX; a
stack backend foi efetivamente migrada em incremento separado.

## Promoção realizada e futuras alterações

A promoção local da etapa 10 registra o alias informado e o contexto da autorização.
Não representa assinatura/autenticação externa. O validador de rascunho permanece
separado e intencionalmente **não** promove documentos; a aprovação é validada por
`vex-policy.mjs`. Nova identidade, validade ou escopo exige nova análise/aprovação.
Os críticos Spring nunca foram cobertos pela VEX; sua remediação foi a migração
da stack, não uma exceção adicional. A aprovação original vence em
`2027-01-01T20:47:13.229Z` e não representa aprovação para produção.

Referências: [OpenVEX 0.2.0](https://github.com/openvex/spec/blob/main/OPENVEX-SPEC.md),
[purl OCI](https://github.com/package-url/purl-spec/blob/main/types/oci-definition.json),
[advisory Go](https://vuln.go.dev/ID/GO-2026-4337.json).
