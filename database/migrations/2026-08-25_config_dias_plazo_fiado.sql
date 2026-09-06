-- 2026-08-25 — Plazo de fiado (clave dias_plazo_fiado)
--
-- Contexto: al preparar la fila "cuentas por cobrar vencidas" del panel de inicio
-- se buscó contra qué fecha comparar la deuda de un cliente, y no había ninguna:
--
--   * cuentas_corrientes.fecha_vencimiento existe pero está en NULL en las 5
--     cuentas, y la única escritura (CuentaCorrienteDAO.update) no la llama
--     ninguna pantalla. Los reportes topMorosos() y fiadoAging() ya la leen, así
--     que vienen contestando "todo sin vencimiento" desde siempre.
--   * cuentas_corrientes.fecha_ultima_compra NO sirve: actualizarSaldo() la pisa
--     con NOW() en todo cambio de saldo, sin mirar el signo del monto. O sea que
--     un pago —o una devolución— rejuvenece la deuda.
--
-- Decisión: un plazo GLOBAL, acá, en vez de una columna por cuenta. Es la opción
-- que no cierra puertas — la definición de "vencida" queda en un solo método
-- (CuentaCorrienteService.resumenVencidas), así que pasar a plazo por cliente más
-- adelante no obliga a tocar las pantallas que lo muestran.
--
-- La antigüedad de la deuda NO sale de este plazo ni de ninguna columna: se mide
-- desde la primera deuda posterior a la última vez que la cuenta quedó en cero
-- (ver CuentaCorrienteDAO.findDeudasVigentes).
--
-- 30 días es el mismo default que aplica el código si esta clave falta, así que
-- correr o no correr esta migración NO cambia ningún número. Lo que cambia es que
-- el plazo pasa a ser editable desde Configuración → FIADO.
--
-- Idempotente: se puede correr más de una vez sin duplicar filas.

INSERT INTO configuracion (clave, valor, descripcion)
SELECT 'dias_plazo_fiado', '30',
       'Dias para considerar vencida una deuda de fiado'
WHERE NOT EXISTS (
    SELECT 1 FROM configuracion WHERE clave = 'dias_plazo_fiado'
);

-- Verificación:
-- SELECT clave, valor, descripcion FROM configuracion WHERE clave = 'dias_plazo_fiado';
