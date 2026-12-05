# myBateria: configuración y pendientes

Qué está hecho, qué tienes que configurar en Supabase, cómo probarlo y qué falta desarrollar.

> Los nombres de menú del panel de Supabase pueden cambiar ligeramente con el tiempo.

## 1. Estado actual

| Parte | Estado |
|---|---|
| App Android (Bluetooth, gráficas, control, alertas, demo) | Compila y pasa pruebas. **Sin validar con una batería real** |
| Cuentas, ajustes sincronizados, repetidor, QR, visor remoto, historial | Compila. **Sin probar de punta a punta** |
| Base de datos y permisos | Aplicada en el proyecto `myBateria`; la prueba de reglas pasa |
| Remoto por consulta a la base (solo cambios, cada 10 s) | Prueba de reglas correcta; **sin probar con dos teléfonos** |
| APK | GitHub Actions la compila y la guarda en `apk/` en cada push a `main` |

## 2. Lo que tienes que hacer en Supabase

Panel: <https://supabase.com/dashboard/project/aohwtjofrbqvkuxhbabe>

Las tablas, funciones y permisos **ya están creados**. Solo falta la configuración que se hace a mano.

### Paso 1. Cerrar el acceso público de Realtime (urgente)

- [ ] *Realtime → Settings* → desactivar **Allow public access** → guardar.

El repositorio es público y la APK lleva la clave publicable. Con esta opción activa, cualquiera puede gastar
tu cuota de mensajes sin tener cuenta. Desde la versión 0.10.0 la app no usa Realtime, así que no se rompe nada.

### Paso 2. Direcciones de retorno

- [ ] *Authentication → URL Configuration*
- [ ] **Site URL:** `mibateria://auth`
- [ ] **Redirect URLs**, añadir las dos:
  ```
  mibateria://auth
  mibateria://auth/recovery
  ```

Sin esto, los enlaces de confirmación y recuperación no vuelven a la app. El esquema sigue siendo `mibateria`
(sin la "y"): es un identificador interno y debe escribirse exactamente así.

### Paso 3. Correo (SMTP)

El correo integrado de Supabase solo envía a miembros de tu equipo y muy pocos mensajes por hora. Para que
otras personas puedan registrarse necesitas un SMTP propio.

**Opción sin dominio propio (Gmail):**

1. En tu cuenta de Google, activa la **verificación en dos pasos**.
2. Crea una **contraseña de aplicación** en <https://myaccount.google.com/apppasswords>.
3. En Supabase, *Authentication → Emails → SMTP Settings* → activa el SMTP propio:

| Campo | Valor |
|---|---|
| Sender email | tu dirección de Gmail |
| Sender name | `myBateria` |
| Host | `smtp.gmail.com` |
| Port | `587` |
| Username | tu dirección de Gmail |
| Password | la contraseña de aplicación |

- [ ] SMTP guardado.
- [ ] *Authentication → Rate Limits*: revisa el límite de correos por hora.

Esa contraseña se escribe **solo en el panel**: nunca en el repositorio ni en un chat. Tus usuarios verán tu
dirección como remitente. Cuando tengas un dominio, conviene pasar a un servicio de correo transaccional
(Resend, Brevo, Postmark).

**Solo para probar sin SMTP:** desactiva *Confirm email* en *Authentication → Sign In / Providers → Email*.
La recuperación de contraseña seguirá sin funcionar para correos ajenos. Vuelve a activarlo después.

### Paso 4. Reglas de la cuenta

En *Authentication → Sign In / Providers → Email*:

- [ ] **Enable Email provider:** activado.
- [ ] **Confirm email:** activado.
- [ ] **Minimum password length:** `8` (la app ya exige 8).

### Paso 5. Correos en español (opcional)

*Authentication → Emails → Templates*. Conserva `{{ .ConfirmationURL }}` tal cual.

**Confirm signup**, asunto `Confirma tu cuenta de myBateria`:

```html
<h2>Confirma tu cuenta</h2>
<p>Abre este enlace <strong>desde el teléfono donde tienes myBateria</strong>:</p>
<p><a href="{{ .ConfirmationURL }}">Confirmar mi correo</a></p>
```

**Reset password**, asunto `Recupera tu contraseña de myBateria`:

```html
<h2>Nueva contraseña</h2>
<p>Abre este enlace <strong>desde el mismo teléfono donde la pediste</strong>:</p>
<p><a href="{{ .ConfirmationURL }}">Definir una contraseña nueva</a></p>
<p>Si no lo pediste, ignora este correo.</p>
```

### Paso 6. Seguridad de tus accesos

- [ ] Revoca en <https://supabase.com/dashboard/account/tokens> el token que está en texto plano en
      `~/.claude/mcp.json` y borra esa entrada. Si el CLI usaba el mismo, ejecuta `supabase login`.
- [ ] Activa la verificación en dos pasos en Supabase y en GitHub.
- [ ] **Haz una copia de seguridad de la clave de firma y su contraseña** en un lugar privado (gestor de
      contraseñas o unidad cifrada). Si se pierden, no se podrá volver a actualizar la app: todos tendrían que
      desinstalarla. GitHub no permite descargar los secretos.
- [ ] (Opcional) Autoriza el MCP: abre `claude` en el proyecto, escribe `/mcp` y elige `supabase`.

## 3. Cómo probar

Necesitas la APK, dos teléfonos y dos correos distintos. Al menos uno **no** debe ser de tu equipo de Supabase.

**Cuenta**

- [ ] Crear cuenta → llega el correo → el enlace abre la app con la sesión iniciada.
- [ ] Cerrar sesión → *Olvidé mi contraseña* → el enlace pide la contraseña nueva.
- [ ] Iniciar sesión con la nueva.
- [ ] Cambiar tema y una alerta; iniciar sesión en el otro teléfono y ver que llegan.

**Batería (teléfono A)**

- [ ] Conectar por Bluetooth y comparar voltaje, corriente y carga con la app original del fabricante.
- [ ] Tras unos minutos, *Parámetros* indica "Incluye el historial guardado en la cuenta".
- [ ] Activar *Modo repetidor* → pasa a "Activo".
- [ ] Apagar la pantalla 15 minutos: debe seguir transmitiendo. Quita las restricciones de batería en
      *Ajustes → Notificaciones*.

**Remoto (teléfono B, con datos móviles)**

- [ ] Escanear el QR → aparece la batería → *Ver en vivo* se actualiza cada 10 s (la primera vez, hasta 30 s).
- [ ] El mismo QR no sirve una segunda vez.
- [ ] La pestaña *Control* indica que no está disponible.
- [ ] *Parámetros* muestra el historial, incluidos 7 y 30 días.
- [ ] Apagar el repetidor: B indica "sin señal del repetidor" en menos de un minuto.
- [ ] En A, *Quitar* al usuario: B pierde el acceso en unos segundos.
- [ ] Los dos teléfonos deben tener la versión 0.10.0 o posterior.

**Sin internet**

- [ ] Con A en modo avión y conectado a la batería 5 minutos, al volver la red el historial se completa.

## 4. Lo que falta desarrollar

| Prioridad | Tarea | Por qué importa |
|---|---|---|
| Media | Avisar dentro de la app de que hay una versión nueva | Las actualizaciones se instalan encima, pero hay que ir a descargarlas |
| Baja | Activar la reducción de código (R8) tras validar en teléfonos | La APK pesará menos; hay que volver a probar todo |
| Alta | **Validar con hardware**, sobre todo MOS y calibración | Escriben en el BMS con registros no verificados |
| Alta | **Borrar la cuenta desde la app** y publicar una política de privacidad | Hay usuarios externos y se guardan sus datos. Mientras tanto: *Authentication → Users → Delete* |
| Media | Avisos push al observador con la app cerrada | Hoy sus alertas solo funcionan con la app activa. Requiere Firebase |
| Media | Reconectar solo tras reiniciar el teléfono | Un repetidor desatendido se queda sin transmitir |
| Media | Historial con la pantalla apagada sin modo repetidor | Android puede pausar la app y dejar huecos. Activa la *Barra de notificación* |
| Baja | Ver el historial propio sin tener la batería conectada | Hoy se ve conectado por Bluetooth o en remoto |
| Baja | Guardar en disco las muestras pendientes de subir | Si Android cierra la app sin internet, se pierden |
| Baja | Renombrar identificadores internos (`com.mibateria.app`, `mibateria://`) | Hacerlo antes de publicar en Google Play; después no se puede cambiar el identificador |

## 5. Límites del plan gratuito

Cifras a comprobar en <https://supabase.com/pricing>.

| Recurso | Límite | Qué significa aquí |
|---|---|---|
| Base de datos | 500 MB | Una batería registrando 24/7 ocupa **6,5 MB** por 30 días (medido): unas 70 baterías como máximo |
| Tráfico de salida | 5 GB al mes, para toda la organización | Un observador mirando 24/7 hace unas 8 600 consultas al día; se estiman menos de 300 MB al mes (sin medir) |
| Inactividad | El proyecto se pausa tras una semana sin uso | Se reactiva desde el panel |

Protecciones ya activas: máximo 10 baterías por cuenta, una muestra por minuto y limpieza diaria de lo que
pase de 30 días. Revisa el consumo en *Organization → Usage*.

## 6. Mantenimiento

- **Publicar una versión:** rama → *pull request* → fusionar en `main`. Actions actualiza `apk/mybateria.apk`
  con un commit propio, así que haz `git pull` antes de seguir.
- **Aprobar cambios de otros:** abre el *pull request* → *Files changed* → *Review changes* → **Approve** →
  vuelve a *Conversation* y fusiona. Revisa con especial atención lo que toque `.github/`, la firma o la base de datos.
- **Tus propios cambios:** GitHub no deja aprobarse a uno mismo. Como administrador, al fusionar marca la opción
  de saltar las reglas (*bypass*).
- **Protección de `main`:** está en *Settings → Rules → Rulesets*. La clave de despliegue
  (*Settings → Deploy keys*, secreto `PUBLISH_DEPLOY_KEY` del entorno `release`) permite que Actions guarde la APK.
  Cualquier clave de despliegue con escritura puede saltarse la regla: no agregues otras.
- **Colaboradores:** dales acceso en *Settings → Collaborators*. No les des el rol de administrador ni los pongas
  en `CODEOWNERS` si quieres seguir siendo la única persona que aprueba.
- **Cambiar la base de datos:** crea una migración nueva en `supabase/migrations/` (no edites las anteriores) y:
  ```bash
  supabase db push --linked
  supabase db query --linked -f supabase/tests/business_rules.sql   # correcto si el error dice ALL_CHECKS_PASSED
  ```
- **No ejecutes `supabase config push`** sin revisar `supabase/config.toml`: sobrescribiría tu configuración
  con valores locales.
- **Secretos de GitHub:** `SUPABASE_URL` y `SUPABASE_PUBLISHABLE_KEY`. Nunca la clave `service_role`.
- **Firma:** `SIGNING_KEYSTORE_BASE64` y `SIGNING_STORE_PASSWORD` están en el entorno `release`
  (*Settings → Environments*), que solo puede usar `main`. No cambies la clave: la APK publicada dejaría de
  actualizarse. El número de versión interno sube solo en cada publicación.
- **No renombres `.github/workflows/build.yml`** ni crees el repositorio de nuevo sin ajustar el número de versión:
  se calcula con el contador de ejecuciones y Android no instala una versión con un número menor.
