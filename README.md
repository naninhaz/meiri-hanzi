# 每日汉字 — Měirì Hànzì

Aplicativo Android de estudo de mandarim para iniciantes, em português brasileiro. Inclui 108 caracteres simplificados, com exemplos, pinyin, vocabulário e prática de escrita.

## Instalação no celular

1. Baixe [MeiriHanzi-v1.0.apk](https://raw.githubusercontent.com/naninhaz/meiri-hanzi/7539bd41c29bbda12b0fbe0f5c58c6cd998460de/MeiriHanzi-v1.0.apk) na [release v1.0](https://github.com/naninhaz/meiri-hanzi/releases/tag/v1.0).
2. Abra o APK em **Downloads** ou no app **Arquivos**. Se o Android pedir, permita temporariamente que esse app instale arquivos APK, então toque em **Instalar**.
3. Abra **每日汉字**, toque em **Começar** e permita as notificações se quiser responder pelo bloqueio e receber o relatório.
4. Em **Hoje → Tela de bloqueio**, ajuste a prévia e toque em **Ativar papel de parede**. Bloqueie o celular e confira se a posição deixa espaço para o relógio, as notificações e o leitor de digitais.
5. Para adivinhar, selecione **Ajustes → Modo → Desafio**. Expanda a notificação e toque em **Responder** ou **Não sei**. Tocar na notificação abre o desafio ou o resultado depois do desbloqueio.

Se baixou pela seção **Artifacts** do GitHub Actions, abra o ZIP no app **Arquivos**, escolha **Extrair** e abra o APK extraído.

### Notificações e pronúncia

Se o desafio não aparecer, habilite a exibição de notificações na tela de bloqueio nos ajustes do Android. Alguns aparelhos também têm uma opção para mostrar notificações silenciosas. A exibição de conteúdo e a resposta pelo bloqueio seguem as regras de privacidade e autenticação do aparelho.

Em **Ajustes → Pronúncia**, use **Instalar dados da voz** e escolha mandarim (China) para uso offline. O caminho também pode aparecer nos ajustes do Android como **Saída de texto para voz → Instalar dados de voz**. Depois, volte ao app e teste **Ouvir** ou **Devagar**. O áudio depende de o mecanismo TTS instalado oferecer uma voz compatível.

## O que está incluído

- Aprendizado com lição diária de tamanho configurável, desafio com resposta livre, revisão espaçada por caractere e modo aleatório.
- Correção local que trata acentos, variantes cadastradas e erros tipográficos simples. A primeira tentativa de cada desafio é registrada. Revelações sem palpite ficam fora do cálculo de acertos.
- Papel de parede exclusivo do bloqueio via `WallpaperManager.FLAG_LOCK`, com prévia, temas, tamanho e posição. A atualização usa WorkManager com intervalo de 15 a 180 minutos. A troca manual também atualiza a imagem.
- Notificação interativa de desafio via RemoteInput e relatório diário às 21h por padrão. O relatório separa memorização e palpites inéditos.
- Três temas, três personalidades, 190 mensagens no repertório debochado, biblioteca com busca, favoritos, tons, desenho à mão com guia visual, histórico, níveis, XP, recorde e sete conquistas.
- Progresso, preferências, conteúdo e correção no aparelho, com exportação e importação JSON pelo seletor de arquivos do Android. A importação mescla o backup.

## Limites do Android e do conteúdo

As tarefas em segundo plano podem atrasar em repouso ou com restrições de bateria. A rotação ocorre por intervalo ou por ação manual. O app não recebe um evento confiável a cada acendimento de tela quando está suspenso. Depois de reiniciar, o Android pode aguardar o primeiro desbloqueio para restaurar as tarefas.

O app substitui a imagem atual do bloqueio quando você ativa a integração. Desativar interrompe as próximas atualizações. Para substituir a imagem já aplicada, use as configurações de papel de parede do sistema. O Android e os fabricantes podem recortar a imagem ou mostrar o relógio e a pilha de notificações em posições diferentes da prévia.

A progressão é editorial e voltada a iniciantes. As fichas de caracteres individuais não têm selo oficial de nível HSK. A prática de escrita compara visualmente o desenho com dados de traços.

## Testes

O resultado da compilação, da assinatura e dos testes está no [relatório de verificação](VERIFICACAO.md).

## Compilação e futuras atualizações

O projeto usa JDK 17, Gradle 8.13, Android SDK 36, Kotlin, Jetpack Compose, Material 3 e WorkManager. O workflow **Android** roda em pushes para `main` e sob demanda em **Actions → Android → Run workflow**. Ele verifica o conteúdo, executa testes JVM e disponibiliza o APK como artefato quando a assinatura está configurada.

Para instalar uma atualização sobre a versão atual, mantenha `applicationId` e certificado de assinatura e aumente `versionCode`. Antes de atualizar, você pode salvar uma cópia do progresso em **Ajustes → Exportar progresso**. O segredo de repositório `HANZI_SIGNING` deve conter o pacote privado de assinatura correspondente à v1.0. Guarde uma cópia privada desse pacote em um gerenciador de senhas ou armazenamento seguro. A chave e a senha ficam fora do código-fonte.

## Créditos

- Noto Serif SC, subconjunto para caracteres e frases do aplicativo, sob a [SIL Open Font License 1.1](app/src/main/assets/OFL-Noto.txt). [Fonte original](https://github.com/google/fonts/tree/main/ofl/notoserifsc)
- Dados de ordem de traços do Hanzi Writer Data 2.0.1, derivados de Make Me a Hanzi sob a [Arphic Public License](app/src/main/assets/strokes/ARPHICPL.TXT). [Hanzi Writer Data](https://github.com/hanzi-writer/hanzi-writer-data) · [Make Me a Hanzi](https://github.com/skishore/makemeahanzi)
- Fichas, exemplos, traduções, repertório de mensagens e interface elaborados para o projeto.
