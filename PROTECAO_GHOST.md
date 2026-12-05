# Proteção Ghost

- A abertura do app faz um GET em `/api/status` com `Accept: application/json`.
- A tela principal só é carregada quando o HTTP é exatamente 200 e o JSON contém `ok=true`, `active=true` e `status="active"`.
- HTTP diferente de 200, JSON inesperado ou falha de rede encerra a Activity antes de abrir a interface principal.
- As URLs das APIs Lovable (validate/status) e Status200 são fornecidas pela biblioteca JNI `libghost.so`, com codificação XOR para dificultar busca estática casual.
- R8 está habilitado em debug e release; `NativeConfig` é mantida para resolução JNI.
- O asset `PROTECT BY GHOST.txt` foi adicionado conforme solicitado.

Observação: codificação/obfuscação aumenta o esforço de análise, mas não transforma URLs públicas em segredos. O controle de acesso real deve continuar no servidor.
