# Contrato de datos PulseHome (Arduino/ESP32 <-> Firebase <-> app)

Todo cuelga de `users/{uid}`. El `uid` es el de la cuenta de Firebase Authentication de Nico. El `{id}` es el ID que se escribe al agregar el dispositivo en la app (por ejemplo `arduino-cocina`). Debe ser igual en Firestore y en la Realtime Database.

## 1. Lo que crea la app (Firestore)

`users/{uid}/devices/{id}`

```
name: "Arduino de la cocina"
location: "Cocina"
```

Al agregar el dispositivo con conexión, la app también deja creado el esqueleto en la Realtime Database: `users/{uid}/devices/{id}` con `connected: false` y `config` con la zona y los límites de alerta que la persona eligió al agregar el dispositivo (`alarmActive: false`, `gasThresholdPercent`, `zone`, `limits`). El Arduino debe ACTUALIZAR campos (`update`), no reemplazar el nodo entero (`set`), porque `set` borraría `config`.

## 2. Lo que escribe el Arduino (Realtime Database)

### Estado actual: `users/{uid}/devices/{id}`

```json
{
  "connected": true,
  "reading": {
    "temperatureCelsius": 24.5,
    "relativeHumidity": 48,
    "gasPercent": 6,
    "measuredAtMillis": 1795555334200,
    "source": "arduino"
  },
  "config": {
    "alarmActive": false,
    "gasThresholdPercent": 10,
    "zone": "centro",
    "limits": {
      "tempWarnMin": 18, "tempWarnMax": 27,
      "tempAlertMin": 16, "tempAlertMax": 30,
      "humWarnMin": 30, "humWarnMax": 60,
      "humAlertMin": 25, "humAlertMax": 70
    }
  }
}
```

| Campo | Tipo | Regla |
|---|---|---|
| connected | booleano | Obligatorio. `false` o ausente = Sin conexión |
| wifiRssiDbm | número | Opcional. Intensidad de la señal Wi-Fi en dBm |
| gasSensorOk | booleano | Opcional. `false` cuando el MQ-2 no entrega señal |
| reading.temperatureCelsius | número | Entre -40 y 125 |
| reading.relativeHumidity | número | Entre 0 y 100 |
| reading.gasPercent | número | Entre 0 y 100, como % sobre el aire limpio del lugar. Opcional (sin él la app muestra 0 %) |
| reading.measuredAtMillis | número | Hora en milisegundos desde 1970 (Unix epoch). Debe cambiar en cada lectura nueva |
| reading.source | texto | Opcional, hasta 20 caracteres (`arduino`, `consola`) |
| config.alarmActive | booleano | Estado real de la alarma del Arduino |
| config.gasThresholdPercent | entero | Entre 10 y 40. Lo escribe la app. Gas sobre este valor es ALERTA |
| config.zone | texto | `norte`, `centro`, `sur` o `austral`. Lo escribe la app |
| config.limits.temp* | número | Entre 10 y 40 °C. `Warn` es AVISO (amarillo, solo dentro de la app) y `Alert` es ALERTA (rojo, historial y notificación). Los escribe la app |
| config.limits.hum* | número | Entre 20 y 80 %. Misma lógica de aviso y alerta. Los escribe la app |

El Arduino solo LEE `zone` y `limits` (por ejemplo para encender un LED). Nunca debe escribirlos. Si falta alguna clave de `limits`, la app usa su valor por defecto.

### Cambios bruscos

Si entre dos lecturas separadas por 10 segundos o menos la temperatura cambia 5 °C o más, o la humedad 20 puntos o más, la app avisa "revisa el sensor" (casi siempre es un cable suelto o un sensor con falla) y no lo cuenta como alerta de rango. Si el gas sube 30 puntos o más, se trata como alerta real de fuga. Para que esto funcione, `measuredAtMillis` debe ser la hora real en milisegundos de cada lectura y las escrituras deben usar `update`, no `set`.

La app marca el dispositivo En línea solo si `connected` es `true`. Si el Arduino se apaga, lo ideal es dejar `connected: false` con `onDisconnect()` de Firebase (o que la app lo vea en Sin conexión cuando se actualice).

### Historial: `users/{uid}/history/{id}/{clave}`

Una entrada nueva por lectura (clave `push` de Firebase), con los mismos campos que `reading`. Cada entrada no se puede modificar, pero la persona dueña puede borrar el historial completo.

## 3. Órdenes de la app al Arduino: `users/{uid}/commands/{id}/{clave}`

```json
{ "type": "alarm", "value": "silence", "requestedAtMillis": 1795555334200 }
```

| type | value |
|---|---|
| alarm | `activate`, `silence` o `test` (prueba de 3 segundos del buzzer) |

El Arduino escucha esa ruta, ejecuta la orden, actualiza `devices/{id}/config` (la app espera hasta 8 segundos ese cambio como confirmación) y borra la orden que ya procesó.

## 4. Sensor simulado a mano en la consola (para el miércoles)

1. En la app, pestaña Dispositivos, Agregar dispositivo: ID `sensor-sala`, nombre `Sensor sala`, habitación `Sala`. Aparece Sin conexión y la app crea sola el nodo `users/{uid}/devices/sensor-sala` en la Realtime Database.
2. Firebase Console, Realtime Database, pestaña Datos. Abrir `users`, el `uid` de tu cuenta y `devices`.
3. Si por algún motivo el nodo `sensor-sala` no está (se agregó sin internet), créalo con el signo + y un valor cualquiera como `x`.
4. En los tres puntos del nodo `sensor-sala`, Importar JSON y elegir el archivo `firebase/sensor-sala-ejemplo.json` del proyecto. Ojo: importar reemplaza el contenido del nodo donde lo haces, por eso se hace dentro de `sensor-sala` y no en `users/{uid}`.
5. En la app, el dispositivo pasa a En línea con los valores. Para simular un cambio, edita el valor (por ejemplo `gasPercent` a 45). Si lo subes de golpe desde un valor bajo en menos de 10 segundos, la app lo trata como cambio brusco y también `measuredAtMillis` (súbelo en 1000 o más). La app solo cuenta como lectura nueva, y genera la alerta en el historial, cuando `measuredAtMillis` cambia. Para sacar la hora actual en milisegundos abre la consola del navegador (F12) y escribe `Date.now()`.
6. Para probar las órdenes: en el Panel de control mover la alarma, ver el nodo nuevo en `commands/sensor-sala` y editar a mano `config` en `devices/sensor-sala` para hacer de Arduino. La app lo toma como confirmación.
7. Para probar Sin conexión: cambiar `connected` a `false`.

La consola no pasa por las reglas, por eso se pueden cargar estos datos a mano. El Arduino real sí pasa por las reglas, así que debe iniciar sesión con una cuenta de Firebase Authentication del mismo `uid` (o se amplían las reglas, tema de la pregunta 3 para el profesor).
