# Pandi Calculadora

App Android para calcular el costo de los productos de panadería de Pandi (El estanque café).

- **Ingredientes:** cómo se compra cada uno (cantidad + precio) → precio por kg/litro/unidad.
- **Recetas:** ingredientes con la cantidad usada, cuánto rinde, gastos generales (%), gastos fijos,
  ganancia deseada (%) y precio de venta actual → costo por unidad, precio sugerido y ganancia real.
- Al cambiar un precio se recalculan todas las recetas. Copia de seguridad en JSON (guardar/cargar).
- Datos iniciales: recetas y precios de la planilla Excel que pasó Pandi (`Modelo.kt`, `cargarIniciales`).

## Publicar una versión
1. Subir `versionCode` y `versionName` en `app/build.gradle.kts`.
2. `scripts/publicar.sh` (necesita `~/.android-keys/pandicalculadora.properties`).
   Las apps instaladas se actualizan solas desde la rama `actualizaciones`.
