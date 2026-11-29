# Publicar Halo en Google Play (prueba interna)

La prueba interna publica la app en Google Play solo para ti (o para quien añadas, hasta 100 personas). La ventaja es que se instala desde Play Store: Play Protect deja de bloquearla y las actualizaciones llegan solas. No sale en las búsquedas y Google no la revisa como una app pública.

Necesitas:
- `Halo-<versión>.aab`, el paquete para Google Play, firmado con tu clave `halo-release.jks`.
- La carpeta `imagenes/` y los textos de `ficha.md` y `datos-y-permisos.md`.

## 1. Cuenta de desarrollador (una vez)

1. Entra en https://play.google.com/console/signup con tu cuenta de Google.
2. Elige **cuenta personal** y paga los 25 USD (un único pago).
3. Verifica tu identidad (DNI) y tu teléfono. Google puede tardar unos días.

Las cuentas personales nuevas necesitan una prueba cerrada con 12 personas durante 14 días antes de publicar para todo el mundo. **La prueba interna no tiene ese requisito.**

## 2. Crear la app

Play Console → **Crear aplicación**:
- Nombre: `Halo`
- Idioma predeterminado: Español (España)
- Aplicación, **Gratis**
- Acepta las declaraciones.

## 3. Firma de la app

Al subir el primer AAB, Play Console pregunta por la firma:
- **Opción sencilla (recomendada):** deja que Google gestione la clave de firma. Tu `halo-release.jks` queda como **clave de subida**: la usarás para firmar cada versión nueva y Google la vuelve a firmar con la suya.
- Con esta opción, la versión de Play tiene otra firma que el APK que tienes instalado. Para pasar a la de Play: haz una **copia cifrada** (Ajustes → Datos), desinstala Halo, instálala desde Play y **restaura la copia**.

## 4. Contenido de la app

Play Console → **Política → Contenido de la app**. Rellena cada apartado con `datos-y-permisos.md`:
1. Política de privacidad (URL)
2. Acceso a la app
3. Anuncios
4. Clasificación de contenido
5. Público objetivo
6. Apps de salud
7. Seguridad de los datos
8. ID de publicidad
9. Permisos de Health Connect (aparece al subir el AAB)

## 5. Ficha de Play Store

**Crecimiento → Presencia en Play Store → Ficha principal.** Pega los textos de `ficha.md` y sube el icono, la imagen destacada y las capturas de `imagenes/`.

## 6. Prueba interna

1. **Probar → Prueba interna → Testers**: crea una lista con tu correo de Google y guárdala.
2. **Prueba interna → Crear versión** → sube `Halo-<versión>.aab`.
3. Nombre de la versión: el que propone (por ejemplo `5 (2.1.1)`). Notas: "Primera versión en Google Play".
4. **Siguiente → Guardar → Lanzar en prueba interna**.
5. En **Testers**, copia el **enlace para unirse**, ábrelo en el móvil, acepta y pulsa **Descargar en Google Play**.

## 7. Versiones siguientes

Cada versión nueva lleva un número mayor (`versionCode` en `app/build.gradle.kts`). Para publicarla:

1. Genera el paquete:

   ```bash
   ./gradlew :app:bundleRelease
   ```

2. Súbelo en **Prueba interna → Crear versión**.

Google Play lo instala solo en tu móvil.

## Si algo falla

- **"Debes completar la declaración de Health Connect"**: falta el apartado 9 del paso 4.
- **"El código de versión ya se ha usado"**: sube `versionCode` y vuelve a generar el AAB.
- **El AAB no está firmado con la clave de subida esperada**: lo has firmado con otra clave. Usa siempre `halo-release.jks`.
