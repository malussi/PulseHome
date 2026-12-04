# PulseHome

Aplicación Android para monitorear una casa con sensores IoT. Cada ESP32 instalado en una habitación mide temperatura, humedad y gas y escribe sus datos en Firebase. La app los muestra en tiempo real, avisa cuando algo sale de rango y permite mandar órdenes al dispositivo (activar, silenciar o probar la alarma, y cambiar el nivel de aviso de gas).

Proyecto grupal del ramo TI3042 Aplicaciones Móviles para IoT (INACAP Santiago Centro).

Autores: Matías Cadillo, Nicolás Mellado y Said Sepúlveda

La versión anterior, con MQTT y datos simulados dentro de la app, se reemplazó por esta versión con Firebase.

## 1. Cómo se reparten los datos

| Servicio de Firebase | Qué guarda | Ruta |
|---|---|---|
| Authentication | Solo el inicio de sesión (correo y contraseña, o cuenta de Google) | - |
| Cloud Firestore | Datos estáticos: perfil, nombre, habitación e ID de cada dispositivo, y el historial de alertas | `users/{uid}`, `users/{uid}/devices/{id}`, `users/{uid}/alertas/{id}` |
| Realtime Database | Datos dinámicos: conexión, última lectura, estado de la alarma, zona y límites de alerta, historial de lecturas y órdenes | `users/{uid}/devices/{id}`, `users/{uid}/history/{id}/{clave}`, `users/{uid}/commands/{id}/{clave}` |

El ID del dispositivo es el mismo en Firestore y en la Realtime Database, y es lo que une las dos partes. La app no genera lecturas, solo las lee. El detalle de campos y ejemplos está en `Contrato_Arduino.md`.

## 2. Pantallas

- **Inicio:** un chip por habitación (con ⚠ si tiene una alerta), las tres variables del dispositivo elegido y la última alerta.
- **Dispositivos:** lista de dispositivos con su estado En línea o Sin conexión, y el botón Agregar dispositivo (ID, nombre y habitación).
- **Panel de control:** alarma y nivel de aviso de gas del dispositivo elegido. Cada orden espera hasta 8 segundos la confirmación del ESP32.
- **Otras:** historial y notificaciones de alertas, detalles por variable con gráfico, Perfil y Control de notificaciones.

## 3. Almacenamiento temporal local

La Realtime Database trabaja con persistencia en disco (`setPersistenceEnabled(true)`) y `keepSynced(true)` sobre `users/{uid}/devices`. Sin internet la app sigue mostrando las últimas lecturas, y las órdenes que se envían sin conexión quedan en la cola del celular y se mandan solas al volver la red. Firestore hace lo mismo con los dispositivos que se agregan sin conexión. La pantalla Agregar dispositivo muestra si hay conexión.

## 4. Seguridad

| Control | Implementación |
|---|---|
| Contraseñas | Las guarda Firebase Authentication. La app no las almacena |
| Cifrado en tránsito | Firebase usa HTTPS/TLS. La app no acepta tráfico sin cifrar |
| Control de acceso | Reglas de Firestore (`firestore.rules`) y de la Realtime Database (`firebase/database.rules.json`): cada usuario solo accede a su propio nodo `users/{uid}` y los datos se validan (rangos, tipos y campos permitidos) |
| Fuerza bruta | Bloqueo de 30 segundos tras 5 intentos fallidos de login |
| Información | El error de login es genérico y no revela si el correo existe |
| Datos locales | `google-services.json` está en `.gitignore`. La base de datos conserva una copia en disco para funcionar sin conexión, y al cerrar sesión solo se borran las preferencias de la app |
| Notificaciones | Solo si una variable sigue fuera de rango un tiempo seguido (se elige en Control de notificaciones). Desde 50 °C avisa de inmediato. También avisa si un dispositivo lleva un rato sin conexión |
| Órdenes | Solo valores permitidos (solo alarma: activar, silenciar o probar). Los límites de alerta se validan en la app y en las reglas (temperatura 10 a 40 °C, humedad 20 a 80 %, gas 10 a 40) |
| Eliminación | Desde la app se puede eliminar un dispositivo (con sus lecturas, historial y límites), borrar todos los datos dejando la cuenta, o eliminar la cuenta completa. La cuenta con contraseña se confirma con la contraseña y la cuenta de Google se confirma con Google |
| Acceso con Google | Credential Manager y Firebase Authentication. Requiere activar Google en Authentication, agregar la huella SHA-1 de la app y volver a descargar `google-services.json` |
| Dispositivo | El ESP32 inicia sesión con una cuenta de Firebase del mismo usuario (las reglas exigen el mismo identificador) y se comunica por HTTPS. Las claves reales no están en el repositorio |

## 5. Cómo ejecutar el proyecto

1. Abrir el proyecto en Android Studio.
2. Colocar el `google-services.json` de tu proyecto de Firebase en `app/`.
3. Publicar `firestore.rules` (Firestore, pestaña Reglas) y `firebase/database.rules.json` (Realtime Database, pestaña Reglas).
4. Crear una cuenta en la app y agregar un dispositivo desde Dispositivos.
5. Cargar el sketch de `arduino/PulseHome_ESP32` en el ESP32 (cambiando Wi-Fi y cuenta, ver `arduino/README.md`) o, mientras tanto, cargar los datos a mano en la consola de la Realtime Database (ver `Contrato_Arduino.md`).

## 6. Pruebas unitarias

Se ejecutan con `./gradlew test` y cubren los lectores de datos de Firestore y de la Realtime Database, la validación de dispositivos y órdenes, el estado de las pantallas con varios dispositivos, las alertas y el seguimiento de avisos.

## 7. Hardware

ESP32 DevKit V1 con DHT22 (D4), MQ-2 por divisor de voltaje (D34), LED verde (D25), amarillo (D26), rojo (D27), azul de conexión (D14) y buzzer (D13). El sketch y el detalle del circuito están en la carpeta `arduino`.
