# NFC Fácil — Android 1.0.0

Aplicativo nativo, offline e sem conta ou assinatura. Escolha o tipo, cole o link e pressione Gravar NFC. Suporta links HTTP(S), avaliações Google (cole o link oficial), cartões digitais/link de bio, WhatsApp, Instagram e texto NDEF. Leia, regrave ou esvazie tags compatíveis. O modo em série permite gravar o mesmo conteúdo em várias tags.

Requer Android 6+ com NFC e tags NDEF graváveis (por exemplo NTAG213/215/216). O leitor do cliente não precisa instalar este aplicativo para abrir um link, desde que tenha suporte a NFC. Não clona cartões de pagamento ou acesso, não desbloqueia tags protegidas e não gera placas físicas ou redirecionamentos dinâmicos. A gravação sobrescreve o conteúdo anterior. Use tags de teste.

## Compilar
JDK 17, Android SDK 35, Gradle 8.9. Na pasta nfc-facil: gradle :app:assembleDebug.
GitHub Actions > NFC Fácil - APK > artefato nfc-facil-apk (ZIP contendo APK de teste).
O APK debug é para instalação e testes, não para distribuição comercial. Para atualizações consistentes, configure uma chave de assinatura permanente. A compilação e os testes físicos precisam ser verificados.
