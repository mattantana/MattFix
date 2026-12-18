# MattFix

Aplicativo Android pessoal para baixar áudio em MP3 e vídeo em MP4 a partir de um link, usando o yt-dlp embutido no aparelho.

O MattFix nasceu de um script próprio para Termux e virou um app Android para não depender do terminal no uso diário.

## Recursos

- Campo para colar o link e recebimento de links compartilhados por outros apps.
- Áudio em MP3 salvo direto na pasta `Music`.
- Vídeo em MP4 salvo direto na pasta `Movies`.
- Opções de qualidade para áudio e vídeo.
- Download de playlist inteira em subpasta própria.
- Progresso com percentual, tempo restante, cancelamento e notificação.
- Histórico local dos últimos 20 downloads.
- Limpeza automática de resíduos temporários órfãos.
- Botão para atualizar o yt-dlp para a versão estável mais recente.

## Tecnologia

- Kotlin e Views/XML.
- Pacote: `com.matias.mattfix`.
- Versão atual do código: **1.2.1** (`versionCode 4`).
- Android mínimo: API 26 (Android 8).
- Arquitetura: `arm64-v8a`.
- Motor: [youtubedl-android](https://github.com/yausername/youtubedl-android) 0.18.1, no fork publicado por JunkFood02.
- Componentes embutidos pela biblioteca: yt-dlp, Python 3.12.11 e FFmpeg 7.1.1.

## Como compilar

Pré-requisitos:

- JDK 17.
- Android SDK com platform 35 e build-tools 35.
- VS Code ou Android Studio.

No terminal, dentro da pasta do projeto:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

O APK de depuração é gerado em:

```text
app/build/outputs/apk/debug/app-debug.apk
```

> A chave privada usada para assinar as versões oficiais do MattFix não faz parte deste repositório. Um APK compilado a partir deste código serve para estudo e testes, mas pode não instalar por cima de uma versão assinada com outra chave.

## Estrutura principal

```text
app/src/main/java/com/matias/mattfix/
  MainActivity.kt     tela, compartilhamento e área de transferência
  DownloadService.kt  serviço de download, progresso e atualização
  MediaPublisher.kt   publicação em Music/Movies via MediaStore
  LimpezaResiduos.kt  limpeza de arquivos temporários órfãos
  MattFixLogic.kt     regras de URL, qualidade e nomes de arquivo
  DownloadState.kt    estado compartilhado entre serviço e tela
  HistoryStore.kt     histórico local
```

## Créditos

- [yt-dlp](https://github.com/yt-dlp/yt-dlp), responsável pela extração e pelo download.
- [youtubedl-android](https://github.com/yausername/youtubedl-android), que empacota o motor para Android.
- Python e FFmpeg, embutidos pela biblioteca do motor.

Use apenas para conteúdo que você tem direito de baixar.
