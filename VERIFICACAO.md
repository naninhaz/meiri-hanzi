# Verificação da v1.0

## Arquivo para instalação

- Pacote `br.com.meirihanzi`, versão 1.0, código 1, SDK 26 a partir do Android 8. SDK de compilação e destino 36, correspondente ao Android 16.
- `assembleRelease` com lint de release executado no Cloud. Assinatura APK v2 verificada com `apksigner` e alinhamento de 16 KiB conferido no pacote com `zipalign` e nos segmentos da biblioteca ARM64 com `readelf`.
- A cópia instalável foi baixada novamente do GitHub e comparada byte a byte com a compilação do Cloud.
- SHA-256 do APK `f7d479cad36d1081adac090402b628ea7e0e2075c144c1b77a8cbeffecc4d81f`.
- SHA-256 do certificado de assinatura `fdea6ece8404df5b20286ee3f0feb7d86be8f7a13e4964ae9475a5b6c85ce202`.

## Testes automatizados

| Verificação | Resultado |
| --- | --- |
| Regras de aprendizagem em JVM | 5 testes aprovados. Incluem normalização, sinônimos, erros de digitação, repetição espaçada, estatísticas de inéditos e sequência de estudo. |
| Serviços Android simulados por Robolectric | 7 testes aprovados. Incluem primeira tentativa, leitura de progresso persistido, backup, papel de parede exclusivo do bloqueio, RemoteInput, notificações negadas, relatório com abertura direta, agendamento após evento de reinicialização simulado e mensagens por personalidade. |
| Conteúdo e fontes empacotadas | 108 fichas e arquivos de traços, 190 mensagens e cobertura dos 198 glifos chineses usados na fonte incluída. |
| Operação offline pelo manifesto | O APK final não solicita a permissão `INTERNET`. O áudio usa uma voz offline instalada no mecanismo de síntese do Android. |

O GitHub Actions concluiu a preparação do SDK, a validação automatizada e a compilação do APK de release. A etapa de assinatura aguarda o segredo `HANZI_SIGNING`, que deve conter a chave privada correspondente ao certificado da versão. O APK publicado foi assinado no Cloud e o comando de assinatura do workflow também foi verificado localmente com o mesmo certificado. [Execução do workflow](https://github.com/naninhaz/meiri-hanzi/actions/runs/48200570730)

## Emulador Android 16

A imagem Google APIs x86_64 executou sem aceleração de hardware. O APK publicado foi instalado e abriu a configuração inicial. Em modo avião e com a permissão de notificações negada, a página Hoje exibiu 人 e o pinyin rén. O desafio mostrou o caractere e o campo de resposta, escondeu o significado e aceitou “gente” como sinônimo de “pessoa”. O resultado foi registrado como palpite inédito. A página Progresso mostrou 1 de 108 caracteres estudados e a lição continuou mostrando o mesmo progresso depois de fechar e reabrir o app.

As telas foram renderizadas nos três temas. As capturas confirmaram as cores de fundo Jade (#EAECE2), Papel (#F4E9D5) e Noturno (#171C24). A prévia ajustável abriu e o serviço de papel de parede do Android confirmou uma nova imagem estática de bloqueio, com `mWhich=2` e `mBindSource=SET_STATIC`. O emulador apresentou avisos de travamento do processo de sistema durante a navegação. A resposta pela notificação e o agendamento após reinicialização foram exercitados nos testes simulados.

O teste em um Motorola Edge 50 Fusion real, a disponibilidade da voz chinesa offline no mecanismo instalado e o comportamento de longo prazo das tarefas em repouso exigem verificação no aparelho.
