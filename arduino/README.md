# Sketch del ESP32 de PulseHome

Código del nodo sensor que envía lecturas a Firebase Realtime Database y recibe órdenes de la app.

## Hardware
- ESP32 DevKit V1
- DHT22 en D4
- MQ-2 (salida AO por divisor 10k + 10k) en D34, alimentado con 5 V desde VIN
- LED verde D25, amarillo D26, rojo D27 y azul D14 (330 ohm cada uno)
- Buzzer en D13

## Cómo usarlo
1. Abrir `PulseHome_ESP32/PulseHome_ESP32.ino` en Arduino IDE 2.x con el núcleo esp32 3.x.
2. Cambiar los cuatro datos de la sección "DATOS QUE SE PUEDEN CAMBIAR": nombre y clave del Wi-Fi (2,4 GHz), y correo y clave de una cuenta creada en Firebase Authentication.
3. Elegir la placa "ESP32 Dev Module" y el puerto, y subir a 115200 baudios.
4. Dejar calentar el MQ-2 entre 5 y 10 minutos antes de leer gas.

Las claves reales no están en el repositorio.
