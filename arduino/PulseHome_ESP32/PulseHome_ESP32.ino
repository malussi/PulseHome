/*
  PulseHome - ESP32 con Firebase
  Proyecto TI3042 Aplicaciones Moviles para IoT

  Que hace este programa:
  1. Se conecta al Wi-Fi y toma la hora de internet (NTP).
  2. Inicia sesion en Firebase Authentication con la cuenta del ESP32.
  3. Lee el DHT22 (temperatura y humedad) y el MQ-2 (gas).
  4. Sube la lectura a la Realtime Database (users/{uid}/devices/{id}) y al historial.
  5. Lee las ordenes de la app (activar o silenciar alarma, cambiar umbral de gas),
     las ejecuta y las borra.
  6. Lee cada 30 segundos los limites que guarda la app (zona, estacion o editados a mano).
  7. Maneja los 4 LED y el buzzer con los mismos niveles que la app.

  Librerias necesarias (ya instaladas): DHT sensor library y Adafruit Unified Sensor.
  Placa: ESP32 Dev Module. Monitor serie: 115200 baudios.
*/

#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>
#include <DHT.h>
#include <time.h>

// ---------------------------------------------------------------------
// 1. DATOS QUE SE PUEDEN CAMBIAR
// ---------------------------------------------------------------------

// Wi-Fi (hotspot del celular en 2.4 GHz)
const char* WIFI_NOMBRE = "TU_WIFI";
const char* WIFI_CLAVE  = "TU_CLAVE_WIFI";

// Cuenta de Firebase Authentication creada en la app
const char* CUENTA_CORREO = "correo-del-sensor@ejemplo.cl";
const char* CUENTA_CLAVE  = "TU_CLAVE_DE_LA_CUENTA";

// Proyecto de Firebase (salen de google-services.json)
const char* FIREBASE_API_KEY = "AIzaSyBrxad1S-vVg8uSNgYfqW7OlwduUi1wtsU";
const char* FIREBASE_DB_URL  = "https://pulsehome-b39bd-default-rtdb.firebaseio.com";

// ID del dispositivo, el mismo que se escribio al agregarlo en la app
const char* ID_DISPOSITIVO = "sensor-sala";

// Calibracion del MQ-2 (valor crudo del ADC, de 0 a 4095)
// GAS_AIRE_LIMPIO es el valor en reposo que se vio en el monitor serie (cerca de 210 a 300 con el sensor ya caliente)
// GAS_MAXIMO es el valor que se toma como 100 %. Es una estimacion, no un % del LEL real.
const int GAS_AIRE_LIMPIO = 250;
const int GAS_MAXIMO      = 3000;

// Temperatura que se considera critica y hace sonar la alarma (la misma que usa la app)
const float TEMP_CRITICA = 50.0;

// Cada cuantos milisegundos se hace cada tarea
const unsigned long CADA_LECTURA_MS = 2000;   // leer sensores y actualizar salidas
const unsigned long CADA_ENVIO_MS   = 5000;   // subir lectura a Firebase
const unsigned long CADA_ORDENES_MS = 3000;   // preguntar si hay ordenes nuevas
const unsigned long CADA_HISTORIAL_MS = 60000; // una entrada en el historial por minuto
const unsigned long CADA_CONFIG_MS  = 30000;  // leer los limites que dejo la app
const unsigned long RENOVAR_SESION_MS = 50UL * 60UL * 1000UL;  // la sesion dura 60 min

// ---------------------------------------------------------------------
// 2. PINES
// ---------------------------------------------------------------------
#define PIN_DHT      4
#define PIN_GAS      34
#define PIN_LED_VERDE    25
#define PIN_LED_AMARILLO 26
#define PIN_LED_ROJO     27
#define PIN_LED_AZUL     14
#define PIN_BUZZER   13

DHT dht(PIN_DHT, DHT22);

// ---------------------------------------------------------------------
// 3. VARIABLES DE ESTADO
// ---------------------------------------------------------------------
String idToken = "";          // llave temporal que da Firebase al iniciar sesion
String uid = "";              // identificador de la cuenta
unsigned long sesionDesde = 0;
bool sesionLista = false;

float temperatura = NAN;
float humedad = NAN;
int gasCrudo = 0;
int gasPorcentaje = 0;
bool gasSensorOk = true;      // false si el MQ-2 no manda señal (cable suelto o sin corriente)

// Limites de alerta. Son los valores por defecto de la app. Cada 30 segundos se reemplazan
// por los que la app guardo en Firebase (zona, estacion o los que edito la persona).
// Aviso = fuera del rango comodo (LED amarillo). Alerta = fuera del rango seguro (LED rojo).
float tempAvisoMin = 18.0, tempAvisoMax = 27.0, tempAlertaMin = 16.0, tempAlertaMax = 30.0;
float humAvisoMin = 30.0,  humAvisoMax = 60.0,  humAlertaMin = 25.0,  humAlertaMax = 70.0;
int gasUmbral = 10;           // umbral de gas en %, entre 10 y 40
bool alarmaActiva = false;    // true = el buzzer suena
bool alarmaManual = false;    // true = la persona activo la alarma desde la app y sigue sonando hasta silenciarla
bool alarmaSilenciada = false;// true = se silencio a mano mientras el peligro sigue
int nivelClima = 0;           // 0 normal, 1 aviso, 2 alerta (el peor entre temperatura y humedad)

unsigned long ultimaLectura = 0;
unsigned long ultimoEnvio = 0;
unsigned long ultimaConsultaOrdenes = 0;
unsigned long ultimaConfig = 0;
unsigned long ultimoHistorial = 0;
bool historialIniciado = false;

// Cola de lecturas pendientes (cache del historial).
// Cada minuto se guarda un punto aca. Cuando hay internet se sube y se saca de la cola.
// Si no hay internet, los puntos se quedan esperando con su hora real y se suben al volver.
// Caben 180 puntos (3 horas). Si se llena, se borra el mas antiguo para guardar el nuevo.
struct PuntoHistorial {
  uint64_t medidoEn;    // hora de la medicion en milisegundos desde 1970
  float temperatura;
  float humedad;
  int gas;
};
const int COLA_MAXIMA = 180;
const int SUBIDAS_POR_CICLO = 5;   // cuantos puntos pendientes se suben cada vez, para no frenar el loop
PuntoHistorial cola[COLA_MAXIMA];
int colaInicio = 0;                // posicion del punto mas antiguo
int colaCantidad = 0;              // cuantos puntos hay esperando
int puntosPerdidos = 0;            // puntos borrados porque la cola se lleno

// ---------------------------------------------------------------------
// 4. FUNCIONES AUXILIARES
// ---------------------------------------------------------------------

// Saca el valor de una clave dentro de un texto JSON simple.
// Sirve para valores de texto, numeros y booleanos.
String valorJson(const String& json, const String& clave) {
  String buscada = "\"" + clave + "\"";
  int pos = json.indexOf(buscada);
  if (pos < 0) return "";
  pos = json.indexOf(':', pos);
  if (pos < 0) return "";
  pos++;
  while (pos < (int)json.length() && json[pos] == ' ') pos++;
  if (pos >= (int)json.length()) return "";
  if (json[pos] == '"') {
    int fin = json.indexOf('"', pos + 1);
    if (fin < 0) return "";
    return json.substring(pos + 1, fin);
  }
  int fin = pos;
  while (fin < (int)json.length() && json[fin] != ',' && json[fin] != '}') fin++;
  return json.substring(pos, fin);
}

// Hora actual en milisegundos desde 1970 (formato que usa la app)
uint64_t ahoraMillis() {
  return (uint64_t)time(nullptr) * 1000ULL + (millis() % 1000);
}

String comoTexto(uint64_t numero) {
  char buffer[24];
  snprintf(buffer, sizeof(buffer), "%llu", (unsigned long long)numero);
  return String(buffer);
}

// Hace una peticion a la Realtime Database.
// ruta ejemplo: "/users/UID/devices/sensor-sala"
// Devuelve el codigo HTTP y deja el texto de respuesta en "respuesta".
int pedirDatabase(const char* metodo, const String& ruta, const String& cuerpo, String& respuesta) {
  WiFiClientSecure cliente;
  cliente.setInsecure();   // no valida el certificado, suficiente para el laboratorio
  HTTPClient http;
  String url = String(FIREBASE_DB_URL) + ruta + ".json?auth=" + idToken;
  http.begin(cliente, url);
  http.addHeader("Content-Type", "application/json");
  http.setTimeout(8000);
  int codigo = http.sendRequest(metodo, cuerpo);
  respuesta = (codigo > 0) ? http.getString() : "";
  http.end();
  if (codigo == 401) sesionLista = false;   // la llave vencio, hay que iniciar sesion otra vez
  return codigo;
}

String rutaDispositivo() {
  return "/users/" + uid + "/devices/" + String(ID_DISPOSITIVO);
}

// ---------------------------------------------------------------------
// 5. CONEXION: WI-FI, HORA Y SESION DE FIREBASE
// ---------------------------------------------------------------------

bool conectarWifi() {
  if (WiFi.status() == WL_CONNECTED) return true;
  Serial.print("Conectando al Wi-Fi ");
  Serial.println(WIFI_NOMBRE);
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_NOMBRE, WIFI_CLAVE);
  unsigned long inicio = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - inicio < 20000) {
    digitalWrite(PIN_LED_AZUL, !digitalRead(PIN_LED_AZUL));   // azul parpadea mientras conecta
    delay(300);
  }
  if (WiFi.status() == WL_CONNECTED) {
    Serial.print("Wi-Fi conectado. IP: ");
    Serial.println(WiFi.localIP());
    configTime(0, 0, "pool.ntp.org", "time.nist.gov");
    return true;
  }
  Serial.println("No se pudo conectar al Wi-Fi. Se reintenta en el siguiente ciclo.");
  return false;
}

bool horaLista() {
  return time(nullptr) > 1700000000;   // si es mayor a nov 2023, la hora ya llego de internet
}

bool iniciarSesion() {
  WiFiClientSecure cliente;
  cliente.setInsecure();
  HTTPClient http;
  String url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + String(FIREBASE_API_KEY);
  http.begin(cliente, url);
  http.addHeader("Content-Type", "application/json");
  http.setTimeout(8000);
  String cuerpo = "{\"email\":\"" + String(CUENTA_CORREO) + "\",\"password\":\"" + String(CUENTA_CLAVE) + "\",\"returnSecureToken\":true}";
  int codigo = http.POST(cuerpo);
  String respuesta = (codigo > 0) ? http.getString() : "";
  http.end();

  if (codigo == 200) {
    idToken = valorJson(respuesta, "idToken");
    uid = valorJson(respuesta, "localId");
    sesionDesde = millis();
    sesionLista = (idToken.length() > 0 && uid.length() > 0);
    if (sesionLista) {
      Serial.print("Sesion iniciada en Firebase. uid: ");
      Serial.println(uid);
    }
    return sesionLista;
  }
  Serial.print("Error al iniciar sesion en Firebase. Codigo: ");
  Serial.println(codigo);
  Serial.println(respuesta);
  return false;
}

// Deja todo listo antes de hablar con Firebase. Devuelve true si se puede subir datos.
bool asegurarConexion() {
  if (!conectarWifi()) return false;
  if (!horaLista()) return false;
  if (sesionLista && millis() - sesionDesde > RENOVAR_SESION_MS) sesionLista = false;
  if (!sesionLista) {
    if (!iniciarSesion()) return false;
    leerConfigDeFirebase();
    enviarEstadoAlarma();
  }
  return true;
}

// ---------------------------------------------------------------------
// 6. SENSORES
// ---------------------------------------------------------------------

void leerSensores() {
  float t = dht.readTemperature();
  float h = dht.readHumidity();
  if (!isnan(t)) temperatura = t;   // si el DHT falla una vez, se mantiene el ultimo valor bueno
  if (!isnan(h)) humedad = h;

  // El MQ-2 se promedia en 10 muestras para que el valor no salte
  long suma = 0;
  for (int i = 0; i < 10; i++) {
    suma += analogRead(PIN_GAS);
    delay(5);
  }
  gasCrudo = suma / 10;
  // Un MQ-2 conectado da cientos de unidades con aire limpio. Casi 0 significa cable suelto o sin corriente.
  gasSensorOk = (gasCrudo > 20);
  long porcentaje = (long)(gasCrudo - GAS_AIRE_LIMPIO) * 100L / (GAS_MAXIMO - GAS_AIRE_LIMPIO);
  gasPorcentaje = gasSensorOk ? constrain(porcentaje, 0, 100) : 0;
}

// ---------------------------------------------------------------------
// 7. ALARMA, LED Y BUZZER
// ---------------------------------------------------------------------

// Hay peligro si el gas supera el umbral o la temperatura es critica
bool hayPeligro() {
  return (gasPorcentaje >= gasUmbral) || (!isnan(temperatura) && temperatura >= TEMP_CRITICA);
}

void revisarAlarmaAutomatica() {
  bool peligro = hayPeligro();
  bool estabaActiva = alarmaActiva;

  // Cuando el peligro pasa, la alarma queda lista para sonar de nuevo la proxima vez
  if (!peligro) alarmaSilenciada = false;

  // Suena si la persona la activo a mano, o si hay peligro y nadie la silencio
  alarmaActiva = alarmaManual || (peligro && !alarmaSilenciada);
  if (alarmaActiva != estabaActiva && sesionLista) enviarEstadoAlarma();
}

// Nivel de una medida segun sus limites: 0 normal, 1 aviso, 2 alerta
int nivelDe(float valor, float avisoMin, float avisoMax, float alertaMin, float alertaMax) {
  if (valor < alertaMin || valor > alertaMax) return 2;
  if (valor < avisoMin || valor > avisoMax) return 1;
  return 0;
}

void actualizarSalidas() {
  nivelClima = 0;
  if (!isnan(temperatura)) {
    nivelClima = max(nivelClima, nivelDe(temperatura, tempAvisoMin, tempAvisoMax, tempAlertaMin, tempAlertaMax));
  }
  if (!isnan(humedad)) {
    nivelClima = max(nivelClima, nivelDe(humedad, humAvisoMin, humAvisoMax, humAlertaMin, humAlertaMax));
  }
  bool gasAlto = (gasPorcentaje >= gasUmbral);
  bool hayAlerta = (nivelClima == 2) || gasAlto || alarmaActiva;

  // Mismos niveles que la app:
  // Verde: todo normal. Amarillo: aviso, algo salio del rango comodo.
  // Rojo: alerta, algo salio del rango seguro, o hay gas sobre el umbral o alarma activa.
  // Azul: conectado a Firebase.
  // Un sensor de gas sin señal cuenta como aviso: el verde no debe decir que todo está normal.
  digitalWrite(PIN_LED_VERDE, (nivelClima == 0 && gasSensorOk && !hayAlerta) ? HIGH : LOW);
  digitalWrite(PIN_LED_AMARILLO, ((nivelClima == 1 || !gasSensorOk) && !hayAlerta) ? HIGH : LOW);
  digitalWrite(PIN_LED_ROJO, hayAlerta ? HIGH : LOW);
  // Si el Wi-Fi se cae, el azul se apaga aunque la sesion siga guardada.
  digitalWrite(PIN_LED_AZUL, (sesionLista && WiFi.status() == WL_CONNECTED) ? HIGH : LOW);

  // Buzzer intermitente mientras la alarma esta activa
  if (alarmaActiva) {
    digitalWrite(PIN_BUZZER, ((millis() / 300) % 2) ? HIGH : LOW);
  } else {
    digitalWrite(PIN_BUZZER, LOW);
  }
}

// ---------------------------------------------------------------------
// 8. COMUNICACION CON FIREBASE
// ---------------------------------------------------------------------

// Guarda un punto del historial en la cola. Funciona con o sin internet.
// La hora sale del reloj interno del ESP32, que sigue andando aunque se caiga el Wi-Fi.
bool guardarPuntoEnCola() {
  if (isnan(temperatura) || isnan(humedad)) return false;
  if (!horaLista()) {
    Serial.println("Sin hora de internet todavia, no se puede guardar el punto.");
    return false;
  }
  if (colaCantidad == COLA_MAXIMA) {          // cola llena: se descarta el mas antiguo
    colaInicio = (colaInicio + 1) % COLA_MAXIMA;
    colaCantidad--;
    puntosPerdidos++;
  }
  int pos = (colaInicio + colaCantidad) % COLA_MAXIMA;
  cola[pos].medidoEn = ahoraMillis();
  cola[pos].temperatura = temperatura;
  cola[pos].humedad = humedad;
  cola[pos].gas = gasPorcentaje;
  colaCantidad++;
  if (WiFi.status() != WL_CONNECTED || !sesionLista) {
    Serial.printf("Sin conexion: lectura guardada en cola (%d pendientes)\n", colaCantidad);
  }
  return true;
}

// Sube los puntos pendientes, del mas antiguo al mas nuevo, con su hora original.
// Si un envio falla, se detiene y reintenta en el siguiente ciclo. El punto sigue en la cola.
void vaciarCola() {
  if (colaCantidad == 0) return;
  if (WiFi.status() != WL_CONNECTED || !sesionLista) return;
  if (colaCantidad > 1) Serial.printf("Subiendo lecturas guardadas (%d pendientes)...\n", colaCantidad);
  int subidos = 0;
  while (colaCantidad > 0 && subidos < SUBIDAS_POR_CICLO) {
    PuntoHistorial p = cola[colaInicio];
    String cuerpo = "{\"temperatureCelsius\":" + String(p.temperatura, 1) +
                    ",\"relativeHumidity\":" + String(p.humedad, 1) +
                    ",\"gasPercent\":" + String(p.gas) +
                    ",\"measuredAtMillis\":" + comoTexto(p.medidoEn) +
                    ",\"source\":\"arduino\"}";
    String respuesta;
    int codigo = pedirDatabase("POST", "/users/" + uid + "/history/" + String(ID_DISPOSITIVO), cuerpo, respuesta);
    if (codigo != 200) {
      Serial.printf("No se pudo subir el historial (codigo %d). Quedan %d en cola.\n", codigo, colaCantidad);
      return;
    }
    colaInicio = (colaInicio + 1) % COLA_MAXIMA;
    colaCantidad--;
    subidos++;
  }
  Serial.printf("Historial subido: %d. Pendientes: %d\n", subidos, colaCantidad);
  if (colaCantidad == 0 && puntosPerdidos > 0) {
    Serial.printf("Aviso: %d puntos antiguos se perdieron porque la cola se lleno.\n", puntosPerdidos);
    puntosPerdidos = 0;
  }
}

// Sube la lectura actual (el historial lo maneja la cola)
void enviarLectura() {
  if (isnan(temperatura) || isnan(humedad)) {
    Serial.println("Sin lectura valida del DHT22, no se envia.");
    return;
  }
  String lectura = "{\"temperatureCelsius\":" + String(temperatura, 1) +
                   ",\"relativeHumidity\":" + String(humedad, 1) +
                   ",\"gasPercent\":" + String(gasPorcentaje) +
                   ",\"measuredAtMillis\":" + comoTexto(ahoraMillis()) +
                   ",\"source\":\"arduino\"}";

  // La lectura actual lleva ademas la intensidad de la senal Wi-Fi (dBm). El historial no la lleva.
  String lecturaActual = lectura.substring(0, lectura.length() - 1) +
                         ",\"wifiRssiDbm\":" + String(WiFi.RSSI()) +
                         ",\"gasSensorOk\":" + String(gasSensorOk ? "true" : "false") + "}";

  // PATCH actualiza solo estos campos y no borra el resto del nodo (config, limites)
  String cuerpo = "{\"connected\":true,\"reading\":" + lecturaActual +
                  ",\"config/alarmActive\":" + String(alarmaActiva ? "true" : "false") + "}";
  String respuesta;
  int codigo = pedirDatabase("PATCH", rutaDispositivo(), cuerpo, respuesta);

  Serial.printf("Temp: %.1f C | Hum: %.1f %% | Gas crudo: %d | Gas: %d %% | Alarma: %s | Firebase: %d | cola: %d\n",
                temperatura, humedad, gasCrudo, gasPorcentaje,
                alarmaActiva ? "SI" : "no", codigo, colaCantidad);
  if (!gasSensorOk) Serial.println("AVISO: el MQ-2 no manda senal. Revisa VCC, GND y el cable de AO.");
  if (codigo != 200) Serial.println(respuesta);
}

// Deja en Firebase el estado real de la alarma
void enviarEstadoAlarma() {
  String respuesta;
  String cuerpo = "{\"config/alarmActive\":" + String(alarmaActiva ? "true" : "false") + "}";
  pedirDatabase("PATCH", rutaDispositivo(), cuerpo, respuesta);
}

void enviarUmbral() {
  String respuesta;
  String cuerpo = "{\"config/gasThresholdPercent\":" + String(gasUmbral) + "}";
  pedirDatabase("PATCH", rutaDispositivo(), cuerpo, respuesta);
}

// Lee de Firebase los limites y el umbral de gas que dejo la app (zona, estacion o edicion manual).
// Asi el LED del ESP32 siempre usa los mismos limites que ve la persona en la pantalla.
void leerConfigDeFirebase() {
  String respuesta;
  int codigo = pedirDatabase("GET", rutaDispositivo() + "/config", "", respuesta);
  if (codigo != 200 || respuesta == "null" || respuesta.length() < 3) return;

  // Cada clave es unica dentro de config, por eso valorJson la encuentra aunque este anidada
  String v;
  v = valorJson(respuesta, "tempWarnMin");  if (v.length()) tempAvisoMin = v.toFloat();
  v = valorJson(respuesta, "tempWarnMax");  if (v.length()) tempAvisoMax = v.toFloat();
  v = valorJson(respuesta, "tempAlertMin"); if (v.length()) tempAlertaMin = v.toFloat();
  v = valorJson(respuesta, "tempAlertMax"); if (v.length()) tempAlertaMax = v.toFloat();
  v = valorJson(respuesta, "humWarnMin");   if (v.length()) humAvisoMin = v.toFloat();
  v = valorJson(respuesta, "humWarnMax");   if (v.length()) humAvisoMax = v.toFloat();
  v = valorJson(respuesta, "humAlertMin");  if (v.length()) humAlertaMin = v.toFloat();
  v = valorJson(respuesta, "humAlertMax");  if (v.length()) humAlertaMax = v.toFloat();
  v = valorJson(respuesta, "gasThresholdPercent");
  if (v.length()) {
    int umbral = v.toInt();
    if (umbral >= 10 && umbral <= 40) gasUmbral = umbral;
  }
  Serial.printf("Limites: temp aviso %.0f-%.0f alerta %.0f-%.0f | hum aviso %.0f-%.0f alerta %.0f-%.0f | gas %d %%\n",
                tempAvisoMin, tempAvisoMax, tempAlertaMin, tempAlertaMax,
                humAvisoMin, humAvisoMax, humAlertaMin, humAlertaMax, gasUmbral);
}

// Ejecuta una orden que mando la app
// Prueba de alarma pedida desde la app: LED rojo y buzzer durante 3 segundos, sin cambiar el estado de la alarma.
void pruebaAlarma() {
  for (int i = 0; i < 6; i++) {
    digitalWrite(PIN_LED_ROJO, HIGH);
    digitalWrite(PIN_BUZZER, HIGH);
    delay(250);
    digitalWrite(PIN_LED_ROJO, LOW);
    digitalWrite(PIN_BUZZER, LOW);
    delay(250);
  }
}

void ejecutarOrden(const String& tipo, const String& valor) {
  if (tipo == "alarm") {
    if (valor == "activate") {
      alarmaManual = true;
      alarmaActiva = true;
      alarmaSilenciada = false;
      Serial.println("Orden: activar alarma");
    } else if (valor == "test") {
      Serial.println("Orden: prueba de alarma");
      pruebaAlarma();
    } else if (valor == "silence") {
      alarmaManual = false;
      alarmaActiva = false;
      alarmaSilenciada = hayPeligro();
      Serial.println("Orden: silenciar alarma");
    }
    enviarEstadoAlarma();
  } else if (tipo == "gas_threshold") {
    int nuevo = valor.toInt();
    if (nuevo >= 10 && nuevo <= 40) {
      gasUmbral = nuevo;
      Serial.print("Orden: nuevo umbral de gas ");
      Serial.println(gasUmbral);
      enviarUmbral();
    }
  }
}

// Pregunta si hay ordenes nuevas, las ejecuta y las borra
void revisarOrdenes() {
  String rutaOrdenes = "/users/" + uid + "/commands/" + String(ID_DISPOSITIVO);
  String respuesta;
  int codigo = pedirDatabase("GET", rutaOrdenes, "", respuesta);
  if (codigo != 200 || respuesta == "null" || respuesta.length() < 5) return;

  // La respuesta tiene la forma {"clave1":{...},"clave2":{...}}
  int i = respuesta.indexOf('"');
  while (i >= 0) {
    int finClave = respuesta.indexOf('"', i + 1);
    if (finClave < 0) break;
    String clave = respuesta.substring(i + 1, finClave);
    int inicioObjeto = respuesta.indexOf('{', finClave);
    int finObjeto = respuesta.indexOf('}', inicioObjeto);
    if (inicioObjeto < 0 || finObjeto < 0) break;
    String orden = respuesta.substring(inicioObjeto, finObjeto + 1);

    ejecutarOrden(valorJson(orden, "type"), valorJson(orden, "value"));

    String respuestaBorrado;
    pedirDatabase("DELETE", rutaOrdenes + "/" + clave, "", respuestaBorrado);

    i = respuesta.indexOf('"', finObjeto + 1);
  }
}

// ---------------------------------------------------------------------
// 9. SETUP Y LOOP
// ---------------------------------------------------------------------

void setup() {
  Serial.begin(115200);
  delay(500);
  Serial.println();
  Serial.println("PulseHome ESP32 iniciando...");

  pinMode(PIN_LED_VERDE, OUTPUT);
  pinMode(PIN_LED_AMARILLO, OUTPUT);
  pinMode(PIN_LED_ROJO, OUTPUT);
  pinMode(PIN_LED_AZUL, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  analogSetPinAttenuation(PIN_GAS, ADC_11db);   // el ADC lee hasta 3.3 V
  dht.begin();

  // Prueba corta de los LED y del buzzer al encender
  int leds[] = {PIN_LED_VERDE, PIN_LED_AMARILLO, PIN_LED_ROJO, PIN_LED_AZUL};
  for (int i = 0; i < 4; i++) {
    digitalWrite(leds[i], HIGH);
    delay(250);
    digitalWrite(leds[i], LOW);
  }
  digitalWrite(PIN_BUZZER, HIGH);
  delay(150);
  digitalWrite(PIN_BUZZER, LOW);

  asegurarConexion();
}

void loop() {
  unsigned long ahora = millis();

  // Lectura de sensores y salidas, funciona aunque no haya internet
  if (ahora - ultimaLectura >= CADA_LECTURA_MS) {
    ultimaLectura = ahora;
    leerSensores();
    revisarAlarmaAutomatica();
  }
  actualizarSalidas();

  // Un punto del historial por minuto. Se guarda en la cola aunque no haya internet.
  // Si todavia no hay punto valido (sin hora o sin lectura), reintenta cada 5 segundos
  if (ahora - ultimoHistorial >= (historialIniciado ? CADA_HISTORIAL_MS : 5000UL)) {
    ultimoHistorial = ahora;
    if (guardarPuntoEnCola()) historialIniciado = true;
  }

  // Todo lo que necesita internet
  if (ahora - ultimoEnvio >= CADA_ENVIO_MS) {
    ultimoEnvio = ahora;
    if (asegurarConexion()) {
      enviarLectura();
      vaciarCola();      // sube lo que quedo pendiente mientras no habia internet
    }
  }
  if (sesionLista && ahora - ultimaConfig >= CADA_CONFIG_MS) {
    ultimaConfig = ahora;
    leerConfigDeFirebase();
  }
  if (sesionLista && ahora - ultimaConsultaOrdenes >= CADA_ORDENES_MS) {
    ultimaConsultaOrdenes = ahora;
    revisarOrdenes();
  }
}
