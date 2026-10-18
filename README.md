# Mi Batería

App Android (Kotlin + Jetpack Compose) para monitorear por Bluetooth LE una batería con BMS
**JBD / Xiaoxiang** (la que usa la app *XiaoXiangElectric*), con la misma estructura de pantallas
y un dashboard centrado en lo importante: **carga (% y voltaje), tiempo estimado, energía,
potencia y corriente**.

## Pantallas

| Pestaña | Qué muestra |
|---|---|
| **Tiempo real** | Gauge de carga (%), tiempo estimado de carga/descarga, estado de MOS / balanceo / protección, voltaje, corriente, potencia, energía restante (Wh), capacidad (Ah), ciclos, celda máx/mín/diferencia/promedio, temperaturas y voltaje de cada celda |
| **Historial** | Curvas de voltaje de celdas, carga %, temperatura y potencia (con la corriente en el eje derecho); ventanas de 15 min a 24 h |
| **Control** | Interruptores de MOS de carga y descarga (piden confirmación al apagar) |
| **Parámetros** | Información básica y capacidades (solo lectura) |
| **Ajustes** | °C/°F, frecuencia de actualización, desconectar |

Hay un **modo demo** (botón al pie de la lista de dispositivos) que simula una batería de 8S 100 Ah
para probar la interfaz sin estar cerca de la batería.

## Cómo se calcula lo que no viene directo del BMS

- Potencia = voltaje total × corriente (positiva al cargar, negativa al descargar).
- Energía restante = capacidad restante (Ah) × voltaje total.
- Tiempo a carga completa = (capacidad nominal − restante) ÷ corriente de carga.
- Tiempo a vacío = capacidad restante ÷ corriente de descarga.

## Estructura

```
protocol/   Kotlin puro (JVM): tramas JBD, ensamblador de notificaciones BLE, decodificadores. Con pruebas.
app/        Android: cliente BLE, modo demo, ViewModel, pantallas Compose.
```

Protocolo BLE: servicio `0xFF00`, notificaciones `0xFF01`, escritura `0xFF02` (también se admite el
esquema `0xFFE0/0xFFE1`). Comandos usados: `0x03` info básica, `0x04` celdas, `0x05` hardware,
`0xE1` control de MOS.

## Compilar

Requiere JDK 17+ y el SDK de Android (API 35).

```
./gradlew :protocol:test          # pruebas del protocolo
./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
```

Cada push también genera la APK de depuración como artefacto de GitHub Actions.

## Limitaciones actuales

- El historial vive solo en memoria mientras la app está abierta (no se guarda en disco).
- No hay servicio en segundo plano: al cerrar la app o si Android la suspende se corta la conexión.
- Los parámetros (capacidad nominal, nº de celdas, protecciones) son de solo lectura; calibración,
  reinicio de capacidad y ajuste de umbrales no están implementados.
- Sin probar contra una batería real todavía; la lógica del protocolo está cubierta con pruebas
  construidas a partir de los valores de las capturas de la app original.
