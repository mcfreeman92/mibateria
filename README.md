# Mi Batería

App Android (Kotlin + Jetpack Compose) para monitorear por Bluetooth LE una batería con BMS
**JBD / Xiaoxiang** (la que usa la app *XiaoXiangElectric*), con la misma estructura de pantallas
y un dashboard centrado en lo importante: **carga (% y voltaje), tiempo estimado, energía,
potencia y corriente**.

## Pantallas

| Pestaña | Qué muestra |
|---|---|
| **Tiempo real** | Gauge animado de carga (%) con el estado y el tiempo estimado de carga/descarga centrados dentro; estado de MOS / balanceo / protección; voltaje, corriente, potencia, energía restante (Wh), capacidad (Ah), ciclos, celda máx/mín/diferencia/promedio, temperaturas y voltaje de cada celda. En horizontal: la carga a la izquierda y todo el detalle a la derecha, con la navegación en una barra lateral |
| **Parámetros** | Curvas de voltaje de celdas, carga %, temperatura y potencia; la corriente se grafica solo junto a la carga (eje derecho); ventanas de 15 min a 24 h |
| **Control** | Interruptores de MOS de carga y descarga (piden confirmación al apagar) y calibración de corriente y de voltaje por celda (ver abajo) |
| **Alertas** | Límites de alerta: voltaje mín/máx, corriente y potencia máx de carga y de descarga, temperatura mín/máx y carga mínima. Cada límite se activa por separado y su campo lleva una barra segmentada que muestra en vivo el nivel de esa lectura (verde a rojo hacia el límite; invertida en los mínimos) |
| **Ajustes** | Tres pestañas, y se abre en la primera: **Dispositivo** (información de solo lectura y desconectar), **Notificaciones** (barra de notificación, mostrar potencia, restricciones de batería) y **General** (tema claro/oscuro/sistema, °C/°F, frecuencia de actualización, y pegados al fondo la versión instalada y los créditos) |

Hay un **modo demo** (botón al pie de la lista de dispositivos) que simula una batería de 8S 100 Ah
para probar la interfaz sin estar cerca de la batería.

## Segundo plano, barra de notificación y alertas

- **Barra de notificación** (Ajustes > Notificaciones): activa un servicio en primer plano que mantiene la
  conexión Bluetooth con la app cerrada y muestra la carga (también como número en el ícono de la barra de
  estado), el estado, el tiempo de autonomía (descargando) o de carga completa (cargando) y, si lo
  habilitas, la potencia. Si se pierde la señal reintenta la conexión de forma indefinida.
- **Alertas** (pestaña Parámetros): cuando una lectura pasa un límite durante más de 3 s llega una
  notificación con sonido; se repite cada 10 min mientras siga excedido y se retira sola cuando vuelve
  a la normalidad (con un margen del 2 % para que no parpadee). Con la app cerrada solo funcionan si la
  barra de notificación está activa.
- Android 13+ pide permiso de notificaciones al activar cualquiera de las dos.

### Calibración (pestaña Control)

- **Corriente:** sin corriente calibra el cero; cargando o descargando pide la corriente medida con una
  pinza amperimétrica y calibra el sentido que corresponda.
- **Voltaje:** una página con las celdas y un campo por celda para el valor medido con un multímetro.
- Cada calibración entra en modo de fábrica, escribe el valor, guarda y sale (si algo falla sale sin
  guardar), y después lee de nuevo la batería para comprobar que la lectura coincide con lo indicado.
- Seguridad: se rechaza un valor muy lejos de la lectura actual (por ejemplo un cero de más), la
  calibración de corriente exige el sentido de corriente correcto, y el cero exige que no circule corriente.
- Registros usados (mapa de la comunidad, sin validar con hardware): `0x00`/`0x01` modo de fábrica,
  `0xAD` cero, `0xAE` carga y `0xAF` descarga (unidades de 10 mA), `0xB0…` celdas (mV).
- AutoBalance, Borrar advertencias y Reiniciar capacidad aparecen atenuadas: no hay un comando verificado.

### Barra de nivel en cada límite

La escala de cada barra es: voltaje de 2.5 a 3.65 V por celda × número de celdas (LiFePO4); temperatura
de −10 a 60 °C; corriente y potencia de 0 al límite + 25 %; carga de 0 a 100 %. La zona roja empieza en
el límite que escribiste, y pulsa mientras la lectura lo excede. Si la regla está apagada o no hay
conexión, la barra queda gris y vacía. La lógica está en `alerts/AlertMeter.kt` (con pruebas).

## Cuenta y monitoreo remoto (Supabase)

Se abre desde la lista de dispositivos o desde Ajustes > General, en **Cuenta y monitoreo remoto**.

1. **Repetidor (usuario 1):** inicia sesión, conecta la batería por Bluetooth y activa *Modo repetidor*.
   Con *Compartir con QR* muestra un código de un solo uso que vence en 10 minutos (también se puede enviar como texto).
2. **Observador (usuario 2):** inicia sesión con su cuenta y usa *Escanear QR* o *Pegar código*. Desde ese
   momento puede pulsar *Ver en vivo* desde cualquier lugar. Es de **solo lectura**.
3. El dueño puede quitar a un observador en cualquier momento.

Los datos van en vivo por Supabase Realtime (canal privado, cada 2 s y solo si alguien está mirando); en la base
se guarda únicamente la última lectura (una vez por minuto). Tema, unidades, frecuencia y alertas se sincronizan
por usuario.

### Configuración

| Dónde | Qué |
|---|---|
| GitHub > Settings > Secrets > Actions | `SUPABASE_URL` y `SUPABASE_PUBLISHABLE_KEY` (el workflow los pone en la APK) |
| `local.properties` (ignorado por git) | Las mismas dos claves, para compilar en local |
| Supabase > Authentication > URL Configuration | Añadir `mibateria://auth` y `mibateria://auth/recovery` a *Redirect URLs* |
| Supabase > Realtime > Settings | Desactivar *Allow public access* |

La clave *secret* / `service_role` **nunca** va en la app ni en estos secretos.

### Base de datos

```
supabase/migrations/            esquema, seguridad por filas, funciones y permisos de Realtime
supabase/tests/business_rules.sql   prueba de las reglas; siempre hace rollback
supabase db push --linked
supabase db query --linked -f supabase/tests/business_rules.sql   # correcto si el error dice ALL_CHECKS_PASSED
```

No uses `supabase config push` sin revisar `supabase/config.toml`: contiene valores locales por defecto.

El MCP de Supabase para Claude Code está en `.mcp.json`, limitado a este proyecto; se autoriza con `/mcp`.

## Cómo se calcula lo que no viene directo del BMS

- Potencia = voltaje total × corriente (positiva al cargar, negativa al descargar).
- Energía restante = capacidad restante (Ah) × voltaje total.
- Tiempo a carga completa = (capacidad nominal − restante) ÷ corriente de carga.
- Tiempo a vacío = capacidad restante ÷ corriente de descarga.

## Estructura

```
protocol/   Kotlin puro (JVM): tramas JBD, ensamblador de notificaciones BLE, decodificadores. Con pruebas.
app/        Android: cliente BLE, modo demo, BatteryHub (estado del proceso), motor de alertas,
            servicio en primer plano, notificaciones, pantallas Compose.
```

Protocolo BLE: servicio `0xFF00`, notificaciones `0xFF01`, escritura `0xFF02` (también se admite el
esquema `0xFFE0/0xFFE1`). Comandos usados: `0x03` info básica, `0x04` celdas, `0x05` hardware,
`0xE1` control de MOS.

## Compilar

Requiere JDK 17+ y el SDK de Android (API 35).

```
./gradlew :protocol:test :app:testDebugUnitTest   # pruebas del protocolo y de las alertas
./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease    # app/build/outputs/apk/release/app-release.apk
```

**Firma del release:** si existe `keystore.properties` en la raíz (ignorado por git) con `storeFile`,
`storePassword`, `keyAlias` y `keyPassword`, se firma con esa clave. Sin él se firma con la clave de
depuración, suficiente para instalarla en tu teléfono pero no para publicarla.

Cada push también genera la APK de depuración como artefacto de GitHub Actions.

## Limitaciones actuales

- El historial vive solo en memoria mientras el proceso de la app está vivo (no se guarda en disco).
- Si Android mata la app (o reinicias el teléfono) la conexión no se restablece sola; hay que abrir la
  app y conectar. Algunos fabricantes son agresivos con el segundo plano: revisa Ajustes > Notificaciones.
- Los datos del Dispositivo son de solo lectura; AutoBalance, borrar advertencias, reinicio de capacidad y
  ajuste de umbrales de protección del BMS no están implementados.
- Sin probar contra una batería real todavía; la lógica del protocolo y de las alertas está cubierta con
  pruebas construidas a partir de los valores de las capturas de la app original.

---

Desarrollado por WilSoftCenter · © 2026 WilSoftCenter
