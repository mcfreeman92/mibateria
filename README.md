# 🔋 myBateria

[![Build](https://github.com/mcfreeman92/mybateria/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/mcfreeman92/mybateria/actions/workflows/build.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)

App Android para monitorear por **Bluetooth LE** una batería con BMS **JBD / Xiaoxiang** (la que usa la app
*XiaoXiangElectric*), y verla **desde cualquier lugar** a través de un segundo teléfono.

## ⬇️ Descargar

### **[Descargar la APK](https://github.com/mcfreeman92/mybateria/raw/main/apk/mybateria.apk)**

📘 **[Guía de configuración y pendientes](docs/GUIA.md)**

1. Abre el enlace desde el teléfono y descarga el archivo.
2. Ábrelo y permite **Instalar apps desconocidas** cuando Android lo pida.
3. Desde la versión 0.9.0 las nuevas se instalan encima: Android pregunta si quieres **actualizar**. Si tienes
   una anterior a la 0.9.0, desinstálala una única vez (estaba firmada con una clave temporal).

No necesitas cuenta ni batería para probarla: en la lista de dispositivos pulsa **Modo demo**.

> [!WARNING]
> Proyecto en desarrollo y **todavía sin validar con una batería real**. La calibración y los interruptores de
> carga y descarga modifican el comportamiento del BMS: úsalos bajo tu propio riesgo.

## ✨ Qué hace

| Pestaña | Contenido |
|---|---|
| **Tiempo real** | Carga (%), tiempo estimado, voltaje, corriente, potencia, energía restante (Wh), capacidad, ciclos, celdas, temperaturas, estado de MOS, balanceo y protecciones |
| **Parámetros** | Curvas de voltaje de celdas, carga, temperatura, potencia y corriente: de 15 min a 24 h, y hasta 30 días con cuenta |
| **Control** | Interruptores de carga y descarga (con confirmación) y calibración de corriente y de voltaje por celda |
| **Alertas** | Límites de voltaje, corriente, potencia, temperatura y carga mínima, con una barra de nivel en vivo |
| **Ajustes** | Dispositivo, notificaciones, tema, °C/°F, frecuencia de actualización y cuenta |

Además: monitoreo en segundo plano con la carga en la barra de estado, alertas con sonido y orientación
horizontal.

## 🌍 Monitoreo remoto

```mermaid
flowchart LR
    B[Batería + BMS] -- Bluetooth --> R["Teléfono repetidor<br/>(usuario 1)"]
    R -- "solo lo que cambia" --> S[(Supabase)]
    V["Teléfono remoto<br/>(usuario 2)"] -- "pide lo nuevo" --> S
```

1. **Repetidor:** inicia sesión, conecta la batería y activa **Modo repetidor** en *Cuenta y monitoreo remoto*.
2. Pulsa **Compartir con QR**. El código sirve una sola vez y vence en 10 minutos; también se puede enviar como texto.
3. **Observador:** inicia sesión con otra cuenta, usa **Escanear QR** o **Pegar código** y pulsa **Ver en vivo**.

El acceso remoto es de **solo lectura** y el dueño puede retirarlo cuando quiera. Se actualiza cada **10 segundos**
y solo viajan los valores que cambiaron.

## 👤 Cuenta opcional

Bluetooth, gráficas, control, alertas y modo demo **no piden cuenta**. Iniciar sesión (correo y contraseña,
con Supabase Auth) añade el monitoreo remoto, la sincronización de ajustes y alertas, y el **historial de 30 días**
(una muestra por minuto). El historial se puede desactivar o borrar desde *Cuenta y monitoreo remoto*.

**Privacidad:** si usas una cuenta, en el servidor se guardan tu correo, tus ajustes, el nombre y la dirección
Bluetooth de tus baterías, su última lectura si usas el repetidor y, con el historial activado, una muestra por
minuto durante 30 días. Quien tenga acceso a una batería ve también su historial. Sin cuenta, nada sale del teléfono.

La APK de descarga usa el servidor del autor, sobre un plan gratuito: la disponibilidad de las cuentas y del
monitoreo remoto no está garantizada. Puedes [usar tu propio proyecto de Supabase](#tu-propio-supabase).

## 🛠️ Compilar

Requiere JDK 17+ y el SDK de Android (API 36).

```bash
git clone https://github.com/mcfreeman92/mybateria.git
cd mybateria
./gradlew :protocol:test :app:testDebugUnitTest   # pruebas
./gradlew :app:assembleDebug                      # app/build/outputs/apk/debug/app-debug.apk
```

Sin configurar Supabase la app compila y funciona por Bluetooth; solo se desactivan las funciones en la nube.

**Firma del release:** GitHub Actions firma la APK publicada con una clave fija, guardada como secreto del
entorno `release` (solo `main` puede usarlo). En tu PC, `./gradlew :app:assembleRelease` usa la clave de
`keystore.properties` (ignorado por git; `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) y, si no existe,
la de depuración. Un fork necesita su propia clave y su propia huella en `.github/workflows/build.yml`.

### Tu propio Supabase

1. Crea un proyecto en [supabase.com](https://supabase.com) y aplica el esquema:
   ```bash
   supabase link --project-ref TU_PROYECTO
   supabase db push --linked
   supabase db query --linked -f supabase/tests/business_rules.sql   # correcto si el error dice ALL_CHECKS_PASSED
   ```
2. Crea `local.properties` con tus datos:
   ```properties
   SUPABASE_URL=https://TU_PROYECTO.supabase.co
   SUPABASE_PUBLISHABLE_KEY=sb_publishable_...
   ```
   En GitHub Actions, guarda las mismas dos como *Secrets* del repositorio.
3. En el panel de Supabase:
   - *Authentication → URL Configuration*: añade `mibateria://auth` y `mibateria://auth/recovery` a *Redirect URLs*.
   - *Authentication → Emails*: configura un SMTP propio (el integrado solo envía a miembros de tu equipo).
   - *Realtime → Settings*: desactiva *Allow public access* (la app no usa Realtime; así nadie gasta tu cuota).

> [!CAUTION]
> La clave *secret* / `service_role` **nunca** va en la app, en el repositorio ni en estos secretos.

No uses `supabase config push` sin revisar `supabase/config.toml`: contiene valores locales por defecto.

## 🧱 Estructura

```
protocol/   Kotlin puro (JVM): tramas JBD, ensamblador de notificaciones BLE y decodificadores. Con pruebas.
app/        Android (Jetpack Compose): cliente BLE, modo demo, BatteryHub, alertas, servicio y pantallas.
  remote/   Cuentas, repetidor, invitaciones y visor remoto.
supabase/   Esquema, seguridad por filas, funciones y prueba de las reglas.
apk/        Última APK de main, publicada por GitHub Actions.
```

`BmsClient` es la pieza central: Bluetooth, demo y remoto son tres implementaciones, y las pantallas no saben
cuál está activa.

<details>
<summary><b>Detalles técnicos: protocolo, cálculos, alertas y calibración</b></summary>

### Protocolo BLE

Servicio `0xFF00`, notificaciones `0xFF01`, escritura `0xFF02` (también se admite `0xFFE0/0xFFE1`).
Comandos: `0x03` información básica, `0x04` celdas, `0x05` hardware, `0xE1` control de MOS.

### Cálculos

- Potencia = voltaje total × corriente (positiva al cargar, negativa al descargar).
- Energía restante = capacidad restante (Ah) × voltaje total.
- Tiempo a carga completa = (capacidad nominal − restante) ÷ corriente de carga.
- Tiempo a vacío = capacidad restante ÷ corriente de descarga.

### Alertas

Una alerta se dispara cuando la lectura pasa el límite durante más de 3 s, se repite cada 10 min mientras siga
excedida y se retira al volver a la normalidad (margen del 2 %). Con la app cerrada requieren la barra de
notificación activa. La escala de cada barra es: voltaje de 2.5 a 3.65 V por celda (LiFePO4); temperatura de
−10 a 60 °C; corriente y potencia de 0 al límite + 25 %; carga de 0 a 100 %.

### Calibración

- **Corriente:** sin corriente calibra el cero; cargando o descargando pide el valor medido con pinza amperimétrica.
- **Voltaje:** un campo por celda para el valor medido con multímetro.
- Entra en modo de fábrica, escribe, guarda, sale y vuelve a leer para comprobar. Rechaza valores muy lejanos.
- Registros (mapa de la comunidad, **sin validar con hardware**): `0x00`/`0x01` modo de fábrica, `0xAD` cero,
  `0xAE` carga, `0xAF` descarga (unidades de 10 mA), `0xB0…` celdas (mV).

### Remoto

La lectura se divide en 50 posiciones (valores generales y hasta 32 celdas). El repetidor escribe una **máscara de
bits** que indica cuáles cambiaron, seguida solo de esos valores (`push_battery_delta`). Cada observador pide lo
cambiado desde la última versión que tiene (`pull_battery_delta`), así que no puede perderse cambios, y programa la
consulta para justo después de la siguiente escritura.

- Con alguien mirando se escribe al ritmo de refresco elegido, nunca más rápido que cada 10 s.
- Sin nadie mirando o sin cambios, una escritura cada 30 s indica que el repetidor sigue vivo; la primera
  actualización rápida puede tardar ese tiempo.
- Tras 45 s sin escrituras, el observador muestra «sin señal del repetidor».
- Un observador retirado deja de recibir datos en su siguiente consulta.

</details>

## 🚧 Limitaciones y tareas abiertas

- Falta validar con baterías reales (lo que más ayuda: probar y reportar).
- Sin cuenta, el historial vive solo en memoria. Con cuenta se registra mientras Android mantenga viva la app.
- Si Android cierra la app o reinicias el teléfono, hay que abrirla y reconectar.
- AutoBalance, borrar advertencias, reinicio de capacidad y ajuste de umbrales no están implementados.
- Las alertas del observador remoto solo funcionan con la app activa.
- La app no avisa de que hay una versión nueva: hay que descargarla.

## 🤝 Colaborar

Las contribuciones son bienvenidas. Lee [CONTRIBUTING.md](CONTRIBUTING.md) o abre un
[issue](https://github.com/mcfreeman92/mybateria/issues).

## 📄 Licencia

[MIT](LICENSE): puedes usarlo, modificarlo y distribuirlo conservando el aviso de autor. Se entrega sin
garantías.

*myBateria* no está afiliada a JBD ni a XiaoXiang; los nombres se mencionan solo para indicar compatibilidad.

---

Desarrollado por **WilSoftCenter** · © 2026 WilSoftCenter
