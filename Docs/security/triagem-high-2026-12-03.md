# Triagem dos 52 HIGH — MVP local

> **Inventário histórico.** A remediação posterior da [etapa 15](../etapa-15.md)
> atualizou bibliotecas e recompilou o helper. O scan bruto das imagens finais
> registrou zero HIGH/CRITICAL, sem ampliar esta triagem para exceções VEX.

## Resultado e escopo

**Triagem concluída, não remediação dos 52 findings.** Inventário inicial:
`.validation/security/1796298547560-c91ae60a/`, confirmado no novo scan
`.validation/security/1796300928886-09fca944/` de 03/12/2026.
São **52 ocorrências de 35 CVEs distintas**, repetidas entre imagens/subpacotes.
Os HIGH continuam presentes nos relatórios e não receberam exceção VEX.

| Componente | Frontend | PostgreSQL | Total |
|---|---:|---:|---:|
| BusyBox e subpacotes | 3 | 3 | 6 |
| libcrypto3 / libssl3 | 4 | 4 | 8 |
| libxml2 | 6 | 7 | 13 |
| Go stdlib no gosu | 0 | 25 | 25 |
| Total | **13** | **39** | **52** |

Todos os 52 registros possuem `FixedVersion`. Isso comprova que a base do scanner
conhece uma correção, **não** que ela esteja instalada ou disponível numa imagem
oficial pronta. Backend: zero HIGH e zero CRITICAL nesse scan.

**Classificações de alcance neste documento:**

- **Não usado na configuração:** o cenário exige funcionalidade ausente do fluxo
  configurado. Não é declaração formal `not_affected` nem remoção do finding.
- **Não demonstrado:** não foi comprovado nem excluído o caminho até a função
  vulnerável; mantém prioridade de investigação/patch.
- Nenhuma exploração efetiva foi demonstrada. Isso não é prova de segurança geral.

## Pacotes Alpine — 27 ocorrências

F = frontend; P = PostgreSQL. Cada pacote/CVE/imagem é uma ocorrência. A tabela
agrupa essas repetições explicitamente para permitir reconciliação com os JSONs.

| CVE | Pacote e ocorrência | Instalado F / P | Correção indicada | Condição e avaliação |
|---|---|---|---|---|
| CVE-2026-140044 | busybox, busybox-binsh, ssl_client: 3 F + 3 P = **6** | 1.37.0-r31 / 1.37.0-r31 | 1.37.0-r32 | OpenRC iniciar BusyBox httpd sem document root/usuário restrito. Os entrypoints executam Nginx/PostgreSQL, não esse servidor; não usado na configuração. Confirmar mapeamento Alpine antes de qualquer declaração formal, pois a descrição cita busybox-extras-openrc. |
| CVE-2026-107494 | libcrypto3 e libssl3: 2 F + 2 P = **4** | 3.5.9-r1 / 3.5.9-r0 | 3.5.10-r0 | Peer QUIC provoca fila ilimitada e OOM. Não há QUIC/HTTP3 no Nginx configurado, nem QUIC no protocolo PostgreSQL; não usado na configuração. |
| CVE-2026-124709 | libcrypto3 e libssl3: 2 F + 2 P = **4** | 3.5.9-r1 / 3.5.9-r0 | 3.5.9-r2 | QUIC com abertura/reset de streams causa retenção de memória. Mesma limitação de alcance acima. |
| CVE-2026-11979 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r5 | Overflow no xmlcatalog --shell com entrada longa; essa ferramenta interativa não é chamada pela aplicação/configuração. |
| CVE-2026-86138 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r4 | Overflow em xmlDictAddQString. F não configura processamento XSLT/XML; alcance P não demonstrado. |
| CVE-2026-86139 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r4 | Overflow em xmlURIEscapeStr. Mesma classificação do item anterior. |
| CVE-2026-86140 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r4 | Stack overflow em xmlSnprintfElements. Mesma classificação. |
| CVE-2026-86142 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r4 | Heap overflow em processamento XPointer. Mesma classificação. |
| CVE-2026-86143 | libxml2: 1 F + 1 P = **2** | 2.13.9-r3 / 2.13.9-r2 | 2.13.9-r4 | Overflow transmite comprimentos negativos a callbacks de escrita. Mesma classificação. |
| CVE-2026-86144 | libxml2: somente 1 P = **1** | não consta nos HIGH F / 2.13.9-r2 | 2.13.9-r3 | XInclude não propaga flags com loader de recursos externos; possível XXE/SSRF/DoS. Alcance P não demonstrado. |

O PostgreSQL foi compilado com XML/XSLT; por isso **os seis casos P de biblioteca
acima não foram dispensados**. Os endpoints e queries do MVP não demonstram uso
dessas funções específicas, mas suporte compilado e extensões exigem investigação
antes de exposição pública. Não se inferiu a configuração de bancos persistidos
do usuário nem se executaram exploits.

O frontend escaneado é Nginx/Alpine, não o inventário npm. `npm audit` zero não
contradiz os HIGH da imagem. Em `frontend/nginx/nginx.conf`, o servidor só escuta
HTTP em 8080, serve arquivos e faz proxy; não há diretivas QUIC/XSLT/XML.

## Go embutido no gosu — 25 ocorrências

Todas as linhas são uma ocorrência P, target `usr/local/bin/gosu`, tipo `gobinary`,
classe `lang-pkgs`, pacote **stdlib v1.24.6**, plataforma **linux/amd64**.
A coluna de correção lista uma alternativa estável indicada pelo relatório, não
uma instrução para atualizar Go dentro do container. A stdlib está embutida no binário.

| CVE | Correção estável indicada | Condição e avaliação |
|---|---|---|
| CVE-2025-61726 | 1.25.6 | Parse de formulário/query com muitos parâmetros; não usado no CLI. |
| CVE-2025-61729 | 1.25.5 | Formatação de HostnameError de certificado hostil; não usado no CLI. |
| CVE-2026-111943 | 1.26.10 | Verificação X.509/trust store; não usado no CLI. |
| CVE-2026-25679 | 1.26.1 | url.Parse com authority/IPv6 inválido em validação de URLs; não usado no CLI. |
| CVE-2026-27145 | 1.26.4 | Verificação de hostname com muitos SANs/labels; não usado no CLI. |
| CVE-2026-32280 | 1.26.2 | Construção de cadeia X.509 com muitos intermediários; não usado no CLI. |
| CVE-2026-32281 | 1.26.2 | Policy mappings numa cadeia X.509; não usado no CLI. |
| CVE-2026-32283 | 1.26.2 | KeyUpdates TLS 1.3 causando deadlock; não usado no CLI. |
| CVE-2026-33811 | 1.26.3 | LookupCNAME com resolver CGO; evidência desse binário registra CGO=0. |
| CVE-2026-33814 | 1.26.3 | Transporte HTTP/2 recebendo frame size zero; não usado no CLI. |
| CVE-2026-33818 | 1.26.6 | Unmarshal ASN.1 recursivo profundo; não usado no fluxo analisado. |
| CVE-2026-39820 | 1.26.3 | Parsers de endereço/data de e-mail; não usados no CLI. |
| CVE-2026-39821 | 1.26.6 | IDNA/Punycode em autorização por hostname; não usado no CLI. |
| CVE-2026-39822 | 1.26.5 | os.Root e symlink final: **não demonstrado**; requer confirmar funções nas dependências, não basta dizer que o CLI não tem rede. |
| CVE-2026-39836 | 1.26.3 | Dial/LookupPort com NUL no Windows; o sujeito analisado é Linux. |
| CVE-2026-42499 | 1.26.3 | Parser de e-mail consumePhrase; não usado no CLI. |
| CVE-2026-42504 | 1.26.4 | Decodificação de header MIME; não usada no CLI. |
| CVE-2026-56853 | 1.26.6 | Servidor HTTP/2 cleartext e conexões lentas; não usado no CLI. |
| CVE-2026-56858 | 1.26.6 | Renderização html/template; não usada no CLI. |
| CVE-2026-56859 | 1.26.6 | encoding/xml.DecodeElement com recursão profunda; não usado no CLI. |
| CVE-2026-56860 | 1.26.6 | Resolução de URL relativa patológica; não usada no CLI. |
| CVE-2026-56862 | 1.26.6 | KeyUpdates de cliente TLS; não usados no CLI. |
| CVE-2026-78667 | 1.26.9 | Servidor HTTP de arquivos com ranges; não usado no CLI. |
| CVE-2026-78669 | 1.26.9 | Peer HTTP/2 e SETTINGS/streams; não usado no CLI. |
| CVE-2026-97031 | 1.26.9 | Servidor TLS/ECH; não usado no CLI. |

O gosu troca usuário/grupos e executa outro processo; não é o servidor PostgreSQL.
O programa executado por ele **não herda** uma declaração de não aplicabilidade
sobre o helper. Os 24 casos classificados como funcionalidade não usada e o caso
os.Root pendente continuam HIGH no relatório, sem supressões em bloco.

## Decisão proporcional ao MVP e acompanhamento

1. **SEC-HIGH-01 — próxima atualização das imagens:** priorizar bibliotecas runtime,
   especialmente libxml2. Mínimos agregados dos HIGH: BusyBox 1.37.0-r32,
   OpenSSL 3.5.10-r0 e libxml2 2.13.9-r5. Confirmar disponibilidade na distribuição,
   pinning, compatibilidade e regressão; `apk upgrade` sozinho não corrige gosu.
2. **SEC-HIGH-02 — antes de exposição pública:** fechar alcance dos seis casos XML P
   e do caso os.Root, ou atualizar seus componentes. Não marcar como não afetados
   por ausência de um exploit demonstrado.
3. **SEC-HIGH-03 — helper/fornecedor:** acompanhar novo gosu/imagem oficial. A API
   oficial consultada ainda apresentou gosu 1.20, Go 1.24.6. Não foi confirmado
   substituto oficial corrigido. Recompilar helper/banco cria manutenção própria
   e não foi escolhido neste incremento de triagem.
4. **SEC-VEX-01 — até 01/01/2027:** reavaliar a exceção crítica existente antes de
   `2027-01-01T20:47:13.229Z`. Não renovar datas ou ampliar escopo automaticamente.

Este registro organiza a dívida do MVP local; **não é aceite formal de risco para
produção**. A aplicação permanece loopback-only, sem bancos expostos no full-stack,
e esta etapa não altera imagens, volumes ou o threshold CRITICAL do gate.

## VEX e custo

VEX descreve a aplicabilidade de uma vulnerabilidade; não aplica patch nem é um
serviço obrigatório. O projeto usa arquivos OpenVEX JSON e validadores locais:
**sem mensalidade, conta comercial, servidor adicional ou chamada paga**.
Os 30 dias são uma política local de revisão da evidência, não uma licença.

Alternativas: corrigir/trocar o artefato e deixar de precisar da exceção; manter
uma decisão pontual comprovada enquanto se acompanha o fornecedor; ou usar outro
formato aberto como CycloneDX VEX. Trocar de formato não elimina a necessidade de
evidência. Para este MVP, mantém-se somente a exceção já aprovada para
CVE-2025-68121, sem adicionar os HIGH a ela e sem assinatura corporativa fictícia.

## Fontes e limitações

- JSONs Trivy completos e contexto dos scans locais citados acima. `scan-context.json`
  vincula digest/RootFS/relatórios; IDs de manifest e de configuração/tar não devem
  ser comparados como se fossem o mesmo identificador.
- `compose.app.yaml`, `compose.yaml`, Dockerfiles e configuração Nginx.
- `evidence/gosu-cve-2025-68121.json`: análise histórica, não nova análise individual
  de todos os HIGH; hash do binário e arquitetura não mudaram.
- [Release gosu](https://github.com/tianon/gosu/releases/tag/1.20),
  [política do fornecedor](https://github.com/tianon/gosu/blob/1.20/SECURITY.md),
  [OpenVEX](https://github.com/openvex/spec),
  [CycloneDX VEX](https://cyclonedx.org/capabilities/vex/).

As classificações são pesquisa estática, não pentest, prova formal, novo
govulncheck ou auditoria de bancos existentes. A evidência com zero findings de
símbolo para outra análise não autoriza dispensar todos esses casos.
