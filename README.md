# SimpleTrack

App Android simples: mapa, cronômetro, distância e pace para Caminhada ou Bicicleta.
Grava com a tela apagada (serviço em primeiro plano). Sem rede social, sem conta.

## Como gerar o APK
1. Instale o Android Studio (https://developer.android.com/studio).
2. File > Open > selecione a pasta SimpleTrack. Aguarde o Gradle sincronizar.
3. Build > Build APK(s). O arquivo fica em app/build/outputs/apk/debug/app-debug.apk
   (ou conecte o celular com Depuração USB e clique em Run).
4. Envie o APK para o celular e instale (permita "instalar apps desconhecidos").

## Histórico
Ao tocar em Finalizar, a atividade é salva no próprio celular (tempo, distância, pace e trajeto).
O botão "Histórico" no mapa lista tudo; toque numa atividade para ver o trajeto e, se quiser, excluir.

## Dicas
- Permita a localização "Precisa" e as notificações quando o app pedir.
- Em alguns celulares (Xiaomi, Samsung etc.), desative a otimização de bateria para o SimpleTrack,
  para o sistema não encerrar a gravação com a tela apagada.
- O mapa usa OpenStreetMap e precisa de internet para baixar os tiles.
