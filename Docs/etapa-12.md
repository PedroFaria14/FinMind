# Etapa 12 — triagem HIGH e correções do review

## Entrega local

- Triagem de **52 ocorrências HIGH / 35 CVEs distintas**, sem ocultação ou novas
  exceções: [inventário, alcance e ações](security/triagem-high-2026-12-03.md).
- Review da migração e fechamento dos dois findings importantes de SDK:
  [evidências e limites](security/review-migracao-2026-12-03.md).
- Reenvios do corpo já enviado impedidos no transporte, além de retries zero no SDK.
- Envelope original de chat validado antes da conversão que descarta tipos de tools.
- **309 testes** passaram: 87 unitários backend, 56 IT PostgreSQL, 81 frontend,
  81 Node de segurança e 4 E2E. Smokes, persistência/restore e scan também passaram.

## Scan após as correções

Relatórios locais em `.validation/security/1796300928886-09fca944/`, gerados em
**2026-12-03T12:32:40.229Z**, Trivy 0.77.0 fixado por digest.

| Imagem | CRITICAL bruto | Não aplicável aprovado | CRITICAL efetivo | HIGH |
|---|---:|---:|---:|---:|
| Backend | 0 | 0 | 0 | 0 |
| Frontend | 0 | 0 | 0 | 13 |
| PostgreSQL | 1 | 1 | 0 | 39 |

Gate integrado **PASS**, gate bruto **FAIL** pelo caso gosu documentado.
Nenhum dos HIGH foi removido, dispensado ou corrigido por esta triagem.
Os IDs das imagens escaneadas e os hashes/identidades estão em `gate.json` e
`scan-context.json`; raw e effective ficam distintos.

## VEX sem custo e sem mudanças indevidas

É um registro aberto em JSON, sem serviço pago. O prazo de 30 dias é local;
vence em **2027-01-01T20:47:13.229Z**, não é uma licença. A evidência e a decisão
da etapa 10 permanecem intactas, específicas de linux/amd64 e do binário/digest.
Não se estendeu a exceção aos 25 HIGH Go ou a novas imagens.

Para o MVP local, manter uma decisão pontual comprovada custa menos manutenção
do que assumir a compilação do PostgreSQL/helper só para zerar o inventário.
Atualizações compatíveis das imagens e a investigação dos casos pendentes ficam
rastreáveis na triagem; antes de exposição pública, a avaliação deve ser reaberta.

## Versionamento e CI

Publicação autorizada pelo usuário, sem deploy ou publicação de imagens.
Os commits separam política VEX/CI, migração/correções backend e documentos.
Não incluir `.validation/`, dumps, `.env`, credenciais, builds ou node_modules.

O GitHub CLI 2.106.0 foi instalado em escopo de usuário pelo winget, com hash do
instalador verificado. A autenticação não foi fabricada nem extraída de arquivos
de secrets. O acompanhamento autenticado do CI depende de `gh auth login --web
--git-protocol https` concluído pelo usuário; nunca fornecer tokens na conversa.
O resultado remoto deve ser informado pelo run do SHA publicado, não pelo run antigo.
