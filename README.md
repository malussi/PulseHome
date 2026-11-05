# PulseHome

Aplicación Android que simula el monitoreo y control de una casa con sensores IoT. Un celular hace de **sensor de la casa simulado** (publica temperatura, humedad y gas) y otro hace de **monitor familiar** (recibe los datos, muestra alertas y envía órdenes). Los dos se comunican por WiFi con MQTT cifrado, y la cuenta de cada usuario se gestiona con Firebase.

Proyecto grupal de la Unidad 2 del ramo TI3042 Aplicaciones Móviles para IoT (INACAP Santiago Centro).

Autores: Matías Cadillo, Nicolás Mellado y Said Sepúlveda

---

## 1. Problema que resuelve

Las fugas de gas, los aumentos de temperatura y la baja humedad en una casa pueden pasar desapercibidos cuando nadie está presente. PulseHome permite que un familiar vea en su celular el estado de los sensores de la casa, reciba una alerta cuando un valor sale de rango y pueda enviar una orden de vuelta, por ejemplo silenciar la alarma del nodo.

## 2. Dispositivos y roles

| Dispositivo | Rol en la app | Qué hace |
|---|---|---|
| Celular 1 (emulador) | Sensor de la casa (simulado) | Genera lecturas simuladas, las publica por MQTT, recibe órdenes y confirma su ejecución |
| Celular 2 (emulador) | Monitor (familiar) | Recibe lecturas y estado, muestra alertas y envía órdenes |

Por ahora los datos son simulados. El nodo recorre una secuencia de escenarios (normal, temperatura alta, humedad baja, fuga de gas y sensor desconectado) y el monitor puede forzar uno desde el Panel de control.

## 3. Funcionalidades

- Registro e inicio de sesión con correo y contraseña, con rol (monitor o nodo) y código de hogar.
- Recuperación y cambio de contraseña, y edición del nombre de perfil.
- Pantalla de inicio con el estado de temperatura, humedad y gas, y la última alerta.
- Historial de alertas guardado en la nube, que se conserva aunque se cierre la app.
- Cómo empezar: guía de tres pasos que aparece la primera vez y se abre desde Perfil. Explica el código de hogar compartido entre los dos celulares.
- Panel de control: control de la alarma sonora, el nivel de aviso de gas y la situación de prueba del simulador. Cada orden muestra su confirmación.
- Indicador de conexión con el broker y de la última actividad recibida o enviada.

## 4. Arquitectura y herramientas

```
[Sensor de la casa]  --lecturas/estado-->  [Broker MQTT]  --lecturas/estado-->  [Monitor]
[Sensor de la casa]  <--órdenes---------   [Broker MQTT]  <--órdenes---------   [Monitor]

Ambos celulares  <-->  Firebase Authentication (login)  y  Cloud Firestore (perfil y alertas)
```

| Herramienta | Uso | Por qué se eligió |
|---|---|---|
| Kotlin y Android Studio | App Android (minSdk 24) | Herramienta oficial y la del curso |
| Arquitectura por capas (model, data, ui) con ViewModel | Separar lógica, datos y pantallas | Permite probar la lógica sin el celular |
| MQTT con HiveMQ MQTT Client | Comunicación entre celulares | Ver sección 5 |
| EMQX Cloud Serverless | Broker MQTT privado con usuario y contraseña | Plan gratuito, TLS y control de acceso |
| Firebase Authentication | Login | Ver sección 6 |
| Cloud Firestore | Perfil de usuario e historial de alertas | Base en la nube con reglas de acceso por usuario |

## 5. Método de comunicación inalámbrica: MQTT sobre WiFi

| Criterio | Bluetooth | WiFi directo (HTTP) | MQTT sobre WiFi |
|---|---|---|---|
| Distancia | Unos 10 m | Red local | Toda la casa y también fuera de ella con internet |
| Consumo de energía | Bajo | Medio | Bajo, con mensajes pequeños y una conexión abierta |
| Estabilidad | Se corta al alejarse | Hay que consultar una y otra vez | Reconecta sola y conserva el último estado |

Se eligió MQTT porque el monitor y el nodo no necesitan estar cerca. El modelo de publicar y suscribirse permite que el nodo envíe lecturas y reciba órdenes sin conocer al monitor. Los temas son `pulsehome/<código>/lecturas`, `estado`, `comandos` y `config`. El estado del nodo se publica como mensaje retenido y con testamento (*last will*), de modo que el monitor sabe si el nodo se desconectó. Bluetooth se descartó por su alcance corto.

## 6. Autenticación: Firebase Authentication

| Criterio | SQLite local | Firebase Authentication | API con MySQL |
|---|---|---|---|
| Seguridad | Débil, la contraseña queda en el celular | Alta, Google guarda las contraseñas con hash y gestiona la sesión | Depende de cómo se programe el backend |
| Escalabilidad | No sirve entre dos celulares | Alta, sin servidor propio | Alta, pero requiere mantener un servidor |
| Facilidad | Fácil, pero incompleta | Fácil con la librería oficial | La más difícil, hay que construir y alojar el backend |

La app nunca guarda contraseñas. Firebase permite usar la misma cuenta en los dos celulares y evita montar un backend propio.

## 7. Seguridad (ISO/IEC 27400)

| Control | Implementación |
|---|---|
| Cifrado de credenciales | Las contraseñas las almacena Firebase con hash. La app no las guarda |
| Cifrado en tránsito | MQTT por el puerto 8883 con TLS, y Firebase por HTTPS |
| Autenticación en el broker | El broker privado exige usuario y contraseña. Los datos van en `local.properties`, que no se sube al repositorio |
| Control de acceso | Reglas de Firestore: cada usuario solo accede a sus propios datos, las alertas no se pueden modificar y solo el dueño puede borrarlas al eliminar su cuenta |
| Protección de datos sensibles | `google-services.json` y `local.properties` están en `.gitignore`. Al cerrar sesión se borran los datos locales |
| Defensa contra fuerza bruta | Bloqueo de 30 segundos tras 5 intentos fallidos de login |
| Sin filtración de información | El error de login es genérico y no revela si el correo existe |
| Validación de entrada | Los mensajes MQTT se validan y los mensajes demasiado largos o mal formados se descartan |
| Transparencia | Etiqueta Modo demostración mientras los datos sean simulados y pantalla Aviso y privacidad |
| Lecturas recientes | Cada detalle muestra mínimo, promedio y máximo de las últimas 20 lecturas, y un gráfico de línea con la zona segura marcada |
| Notificación al monitor | Solo si una variable sigue fuera de rango un tiempo seguido. El usuario elige el tiempo por variable en Control de notificaciones (al instante hasta 15 min). Una temperatura de 50 °C o más avisa de inmediato, con el número de Bomberos. No reemplaza a un detector de humo |
| Sensor de la casa sin conexión | El monitor recibe un aviso si el nodo lleva un tiempo seguido sin conexión (configurable), para que no quede la casa sin vigilancia sin saberlo |
| Respuesta automática | Si cualquiera de las tres variables sale de rango, el nodo activa la alarma sin esperar al monitor. La alarma suena en el celular nodo hasta que el monitor la silencia. Silenciar no es permanente: cada variable que sale de rango después vuelve a activarla, y las que siguen fuera de rango no la repiten. El prototipo no corta el gas: eso depende de la instalación de cada hogar y queda como trabajo futuro |
| Órdenes seguras | Cada orden tiene identificador y vigencia de 10 min. Se ignoran las repetidas o vencidas |
| Sesión vigente | Al abrir la app se comprueba que la cuenta exista y esté habilitada. Si no, se cierra la sesión |
| Eliminación de datos | En Editar cuenta, con la contraseña, se borran el historial, el perfil y la cuenta de Firebase |
| Transparencia | El registro informa qué datos se guardan y dónde eliminar la cuenta |
| Control de gasto | El broker tiene límite de gasto en 0 y el guardado de alertas se limita a una por tipo cada 5 minutos |

## 8. Pruebas

Las capturas están en la carpeta `docs/capturas`.

| ID | Prueba | Pasos | Resultado esperado | Resultado | Evidencia |
|---|---|---|---|---|---|
| P1 | Registro | Crear cuenta con rol monitor y otra con rol nodo | Cuenta creada y perfil guardado en Firestore | Cumplida | P01_registro_firestore_perfil_usuario.png |
| P2 | Login correcto | Iniciar sesión con credenciales válidas | Entra a la pantalla de inicio | Cumplida | P05_conexion_*.png (entra a Inicio) |
| P3 | Login incorrecto | Usar contraseña errónea | Mensaje genérico de error | Cumplida | P03_login_error_credenciales_incorrectas.png |
| P4 | Bloqueo por intentos | Fallar 5 veces seguidas | Bloqueo de 30 segundos | Cumplida (captura de versión anterior) | P04_login_bloqueo_*.png |
| P5 | Conexión | Abrir nodo y monitor | Ambos en "Conectado al servidor" con TLS | Cumplida | P05_conexion_monitor_conectado.png, P05_conexion_nodo_conectado.png |
| P6 | Datos en vivo | Observar el monitor | El monitor recibe lecturas del nodo con "hace X s" bajo | Cumplida | P05_conexion_*.png, P14_estabilidad_*.png |
| P7 | Órdenes: escenario | Forzar "Temperatura alta" desde el monitor | Confirmación y alerta de temperatura en rojo | Cumplida | P07_escenario_temperatura_panel_monitor.png, P07_escenario_temperatura_inicio_monitor.png |
| P8 | Órdenes: válvula | Retirada del alcance | No aplica: el prototipo solo alerta | No aplica | - |
| P9 | Órdenes: alarma | Pulsar "Silenciar alarma de la casa" en Inicio o en el detalle de la alerta del monitor y confirmar el diálogo | Aparece un aviso con la hora; desaparecen el botón y "Alarma activa"; el sensor muestra "Silenciada" | Cumplida | P09_alarma_detalle_boton_silenciar.png, P09_alarma_inicio_monitor_silenciada.png, P09_alarma_panel_sensor_silenciada.png, P09_alarma_inicio_confirmacion.png |
| P10 | Almacenamiento | Generar una alerta | La alerta aparece en Firestore y en el historial | Cumplida | P10_firestore_alertas_guardadas.png |
| P11 | Consulta | Cerrar y abrir la app | El historial se recupera desde Firestore | Cumplida | P11_historial_alertas_monitor.png |
| P12 | Seguridad: reglas | Revisar `firestore.rules` y el acceso a datos de otro usuario | Acceso denegado | Cumplida | P12_seguridad_realtime_*.png |
| P13 | Seguridad: TLS y broker | Revisar puerto 8883 y credenciales | Conexión cifrada y autenticada | Cumplida | P13_seguridad_emqx_*.png |
| P14 | Estabilidad | Dejar ambos celulares 10 minutos | Siguen conectados y reciben datos | Cumplida | P14_estabilidad_monitor_10min.png, P14_estabilidad_nodo_10min.png |
| P16 | Notificaciones | Mantener un valor fuera de rango y apagar el sensor | Notificación real del sistema por tiempo sostenido y por sensor sin conexión | Cumplida | P16_notificaciones_sistema.png |
| P17 | Guía y registro | Crear cuenta nueva y abrir "Cómo empezar" | Requisitos visibles, "Mostrar contraseña", guía de tres pasos y permiso de notificaciones | Cumplida | P17_registro_vacio.png, P17_registro_sensor_lleno.png, P17_registro_boton_crear.png, P17_guia_como_empezar.png, P17_permiso_notificaciones.png |
| P15 | Reconexión | Apagar y prender el WiFi del emulador | La app reconecta sola | Cumplida (observación directa) | P15_log_desconexion_timeout_de_red.txt |

## 9. Cómo ejecutar el proyecto

1. Abrir el proyecto en Android Studio.
2. Colocar el archivo `google-services.json` de tu proyecto de Firebase en `app/`.
3. Agregar al final de `local.properties` los datos del broker MQTT:
   ```
   mqtt.host=tu-broker.emqxsl.com
   mqtt.usuario=tu_usuario
   mqtt.clave=tu_contraseña
   ```
4. Publicar las reglas de `firestore.rules` en la consola de Firebase.
5. Ejecutar la app en dos emuladores. En uno registrar un usuario con rol nodo y en el otro un usuario monitor, con el mismo código de hogar.

Esos dos archivos no están en el repositorio por seguridad. Si no hay datos de broker en `local.properties`, la app usa un broker público de pruebas sin usuario.

## 10. Maqueta

Las pantallas se encuentran en `docs/capturas`: registro, login, inicio, historial, alertas, dispositivos y Panel de control.

## Detalles de uso

- Evidencia de estos detalles: P18_recomendaciones_y_barra.png.
- Las recomendaciones de cada detalle (temperatura, humedad y gas) aparecen solo cuando esa variable está en alerta.
- La barra inferior de Inicio es roja mientras alguna variable sigue en alerta. Si todo volvió a la normalidad, es verde y muestra la última alerta como dato pasado.
- Antes de la versión final se hizo una revisión de usabilidad con evaluadores simulados con herramientas de inteligencia artificial, no con usuarios reales.
