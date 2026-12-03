# Tavares NFC — Android 1.2.0

Aplicativo nativo, offline e sem conta ou assinatura. Escolha o tipo, cole o link e pressione Gravar NFC. Suporta links HTTP(S), avaliações Google (cole o link oficial), cartões digitais/link de bio, WhatsApp, Instagram e texto NDEF. Leia, regrave ou esvazie tags compatíveis. O modo em série permite gravar o mesmo conteúdo em várias tags.

A galeria requer Android 6+; a gravação requer NFC e tags NDEF graváveis (por exemplo NTAG213/215/216). O leitor do cliente não precisa instalar este aplicativo para abrir um link, desde que tenha suporte a NFC. Não clona cartões de pagamento ou acesso, não desbloqueia tags protegidas e não gera placas físicas ou redirecionamentos dinâmicos. A gravação sobrescreve o conteúdo anterior. Use tags de teste.

## Minha galeria
Crie álbuns, importe várias fotos pelo seletor Android, visualize, mova ou exclua as cópias. As fotos originais são copiadas para armazenamento privado do aplicativo, sem compressão durante a importação. A desinstalação apaga as cópias locais. Exporte um backup ZIP para um local seguro, inclusive um provedor de nuvem que apareça no seletor de documentos, e restaure em outro dispositivo. O ZIP não é criptografado, não há login, servidor, sincronização automática, compartilhamento público ou upload diretamente por NFC. O limite depende do espaço local e da cota do provedor. Backup e restauração devem ser testados antes de apagar fotos originais.

## Compilar
JDK 17, Android SDK 35, Gradle 8.9. Na pasta nfc-facil: gradle :app:assembleDebug.
GitHub Actions > Tavares NFC - APK > artefato nfc-facil-apk (ZIP contendo APK de teste).
O APK debug é para instalação e testes, não para distribuição comercial. Para atualizações consistentes, configure uma chave de assinatura permanente. A compilação e os testes físicos precisam ser verificados.

## Diagnóstico NFC 1.2
Automático usa Foreground Dispatch e entrega a tag por onNewIntent. Leitor nativo NDEF usa Reader Mode; diagnóstico bruto desativa a descoberta NDEF apenas para testar presença física. O modo bruto não grava. O relatório apresenta UID, tecnologias e estado do adaptador. A gravação NDEF verifica tamanho, bloqueio e releitura; formatação requer confirmação posterior. Não há escrita de setores protegidos ou suporte a RFID 125 kHz.
