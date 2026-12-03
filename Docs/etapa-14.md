# Etapa 14 — leitura dos arquivos exportados pelo scanner

## Diagnóstico

Run [47115720348](https://github.com/PedroFaria14/FinMind/actions/runs/47115720348),
commit `6013f3c`: backend, frontend, contratos, E2E, smoke Docker, testes VEX e
upgrade/restore PostgreSQL passaram. O erro 500/503 da etapa 13 foi superado.

O job containers avançou ao Trivy e falhou com:

```text
unable to open /scan/backend.tar: permission denied
```

O processo `docker image save -o` gera um arquivo no host. Em Linux, esse arquivo
pode ter modo 0600 e dono diferente do usuário efetivo no container. Mesmo root
no container não ignora essas permissões quando `CAP_DAC_OVERRIDE` foi removida
por `--cap-drop ALL`. O script não normalizava a permissão do arquivo exportado.
Isso é uma falha operacional do scan, não uma nova vulnerabilidade dispensada.

## Correção mínima

Em `tools/image-scan.mjs`, imediatamente após cada export bem-sucedido:

```javascript
chmodSync(archive, 0o644);
```

Somente o `.tar` recém-gerado no diretório aleatório dessa execução é alterado.
O proprietário mantém leitura/escrita; grupo/outros recebem apenas leitura.
Não há chmod recursivo, mudança de umask, permissão 0777 ou escrita para outros.
O archive contém a imagem, não `.env`, credenciais runtime ou volumes do usuário.
Ele continua sendo removido depois do scan e no cleanup da execução.

Permanecem `--read-only`, `--cap-drop ALL`, `no-new-privileges`, bind mount de
entrada somente leitura, cache/temp próprios e ausência de Docker socket.
Nenhuma capability é restaurada. Se export/chmod/scan falhar, o gate continua ERROR.

## Validação e limites

- `node --check tools/image-scan.mjs`: PASS.
- **81 testes** de gate/draft/VEX: PASS, sem alterações nesses validadores/testes.
- Scan real local: **PASS integrado**, em
  `.validation/security/1796308275071-ab163ba2/`.
- Contagens: 1 crítico bruto gosu, 1 não aplicável pela decisão vigente,
  **0 críticos efetivos**, 13 HIGH frontend e 39 HIGH PostgreSQL preservados.
- O host local é Windows: esse PASS não prova sozinho as permissões POSIX.
  A leitura dos arquivos no Linux será validada pelo scan do novo CI publicado.

Sem mudança de dependências, imagens, API, catálogo, migrations, política do gate
ou evidência/prazo da VEX. A validade continua `2027-01-01T20:47:13.229Z`.
Nenhuma chamada OpenAI, deploy ou publicação de imagens. O resultado remoto deve
ser vinculado ao novo SHA, não atribuído aos runs anteriores que falharam.
