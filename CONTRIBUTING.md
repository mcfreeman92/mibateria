# Cómo colaborar

Gracias por querer ayudar.

## Reportar un problema

Abre un [issue](https://github.com/mcfreeman92/mybateria/issues) con:

- Teléfono y versión de Android.
- Modelo de BMS y número de celdas.
- Qué hiciste, qué esperabas y qué pasó.

No publiques correos, contraseñas, códigos de invitación ni claves.

## Proponer cambios

1. Haz un *fork* (o una rama, si eres colaborador) desde `main`.
2. Usa [Conventional Commits](https://www.conventionalcommits.org/es/) (`feat:`, `fix:`, `docs:`...).
3. Agrega pruebas cuando toques `protocol/`, las alertas o los datos remotos.
4. Abre el *pull request*. GitHub Actions ejecuta las pruebas y compila la APK.

En los *pull requests* desde un fork no hay secretos de Supabase: la APK se compila sin las funciones en la nube.
Para probarlas usa [tu propio proyecto](README.md#tu-propio-supabase).

No modifiques `apk/`: la actualiza el workflow.

### Aprobación

Nadie escribe directamente en `main`. Para fusionar, el *pull request* necesita:

- que las pruebas y la compilación (`build`) pasen, y
- la **aprobación del mantenedor** ([CODEOWNERS](.github/CODEOWNERS)). Si añades commits después, hay que aprobar
  de nuevo.

## Cuidado especial

- **Comandos que escriben en el BMS** (MOS y calibración): indica en el *pull request* con qué hardware los
  probaste. Un registro equivocado puede alterar la configuración de la batería.
- **Cambios en la base de datos:** agrega una migración nueva en `supabase/migrations/` (no edites las
  aplicadas) y amplía `supabase/tests/business_rules.sql`.
- Para una vulnerabilidad de seguridad no abras un issue público: contacta al mantenedor desde su perfil de GitHub.
