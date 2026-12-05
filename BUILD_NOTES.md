# Cap Cut — notas de build

- Projeto Android com Passador de Replay, Bypass SS e tela de Holograma.
- A seção de Texturas foi removida da navegação e da interface.
- Os pacotes de textura e suas miniaturas foram removidos dos assets do aplicativo.
- O utilitário compartilhado de cópia de assets permanece porque é usado pelo pacote de Holograma.
- A validação de chaves do produto Passador de Replay usa POST JSON em `https://ghostcheats.de.deplexo.com/api/passador-replay`, com `key`, `hwid` e `appSlug`/`appVersion`; o `sessionToken` é opcional.
- O acesso exige `success=true`, `status=active`, `killed=false`, `banned=false`, sem pausa e sem expiração vencida (`expiresAt=0` representa sem vencimento).
- O APK release foi compilado e assinado com o certificado SHA-256 fixado pelo módulo `libintegrity`.
