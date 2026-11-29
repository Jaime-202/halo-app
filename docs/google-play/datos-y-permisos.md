# Respuestas para Play Console

Respuestas para los formularios de Play Console → Política → Contenido de la app. Están pensadas para Halo 2.1 tal como es hoy. Si añades funciones que envíen datos fuera del móvil, revísalas.

## Política de privacidad

URL: https://github.com/Jaime-202/halo-app/blob/main/docs/privacidad.md

## Acceso a la app

Toda la funcionalidad está disponible sin restricciones (no hay inicio de sesión).

## Anuncios

No, la app no contiene anuncios.

## ID de publicidad

No, la app no usa el ID de publicidad.

## Clasificación de contenido

- Categoría: "Todas las demás categorías de apps" (no es juego, ni red social).
- Responde "No" a violencia, sexo, lenguaje, drogas, apuestas, interacción entre usuarios, compartir ubicación y compras digitales.
- Resultado esperado: PEGI 3 / Para todos.

## Público objetivo

- Franja de edad: 18 años o más (o 16+). No marques franjas de menores.
- ¿Puede atraer a niños? No.

## Apps de salud (declaración)

Marca:
- Actividad física y forma física
- Nutrición y control del peso
- Sueño

No marques funciones médicas, de investigación clínica ni de salud mental.

## Seguridad de los datos

1. ¿Tu app recoge o comparte alguno de los tipos de datos de usuario requeridos? **Sí** (solo cuando usas la búsqueda de alimentos o las funciones de IA, que envían datos fuera del móvil).
2. ¿Todos los datos se cifran en tránsito? **Sí** (todo va por HTTPS).
3. ¿Ofreces una forma de que los usuarios pidan que se eliminen sus datos? **Sí**: Ajustes → Datos → Borrar todos mis datos. Halo no guarda datos en servidores propios.

Tipos de datos (todos: **recogidos**, **no compartidos**, **procesados de forma efímera**, **opcionales**, finalidad **Funcionalidad de la app**):

| Categoría | Tipo | Por qué |
|---|---|---|
| Salud y forma física | Información sobre salud | Resumen del día enviado a Gemini al pedir consejos de IA |
| Salud y forma física | Información sobre actividad física | Calorías activas, pasos y sueño en ese mismo resumen |
| Fotos y vídeos | Fotos | Foto del plato que decides analizar con IA |
| Actividad en la app | Historial de búsqueda en la app | Texto que buscas en Open Food Facts |

"No compartidos": los envíos los inicias tú para usar una función, así que Google no los considera compartición con terceros.

No declares: ubicación, información personal (el nombre no sale del móvil), información financiera, contactos, mensajes, audio, archivos, calendario (solo se lee en el móvil), identificadores de dispositivo, registros de fallos (se quedan en el móvil).

## Permisos de Health Connect

Al subir el AAB, Play Console pedirá justificar cada permiso de Health Connect. Textos para pegar:

| Permiso | Justificación |
|---|---|
| Pasos | Mostrar los pasos del día y de los últimos 14 días frente al objetivo y calcular el Halo Score. |
| Distancia | Mostrar la distancia recorrida en la pantalla de Salud. |
| Calorías activas | Calcular el gasto del día y el balance entre lo comido y lo gastado. |
| Calorías totales | Calcular el gasto del día cuando la app de origen solo guarda el gasto total. |
| Metabolismo basal | Necesario para leer el gasto total, que Health Connect calcula con el basal. |
| Sueño | Mostrar las horas y fases de sueño de cada noche y calcular la recuperación. |
| Ejercicio | Mostrar las sesiones de entrenamiento y sus minutos en la pantalla de Actividad. |
| Frecuencia cardiaca | Pulso medio y máximo de cada sesión de entrenamiento. |
| Frecuencia cardiaca en reposo | Calcular la recuperación diaria frente a tu media personal. |
| Variabilidad de la frecuencia cardiaca | Calcular la recuperación diaria frente a tu media personal. |
| Escribir nutrición | Opcional: guardar en Health Connect las comidas que el usuario apunta en Halo. |
| Escribir peso | Opcional: guardar en Health Connect los pesajes que el usuario apunta en Halo. |
| Escribir hidratación | Opcional: guardar en Health Connect el agua que el usuario apunta en Halo. |

Uso declarado: funcionalidad de la app. No se usa para publicidad, no se vende y no se transfiere salvo el resumen diario a Gemini cuando el usuario pide consejos de IA.
