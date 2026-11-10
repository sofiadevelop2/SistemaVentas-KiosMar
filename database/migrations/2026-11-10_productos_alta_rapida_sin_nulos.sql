-- 2026-11-10 — Productos del alta rápida con "controla stock" y "controla vencimiento" vacíos
--
-- Contexto: el alta rápida de producto (desde Venta o Compra) no completaba estos dos datos y
-- se guardaban en NULL en lugar de los valores por defecto de la tabla (stock: 1, vencimiento: 0).
-- Consecuencias: esos productos no descontaban stock al vender, y la pestaña Stock de Reportes
-- fallaba al leer el vencimiento ("Reportes no abre").
--
-- Se completan con los mismos valores por defecto de la tabla. Idempotente: solo toca los NULL.

UPDATE productos SET controla_stock = 1 WHERE controla_stock IS NULL;
UPDATE productos SET controla_vencimiento = 0 WHERE controla_vencimiento IS NULL;

-- Verificación (las dos deben dar 0):
-- SELECT COUNT(*) FROM productos WHERE controla_stock IS NULL;
-- SELECT COUNT(*) FROM productos WHERE controla_vencimiento IS NULL;
