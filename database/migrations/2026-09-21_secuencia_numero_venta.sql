-- 2026-09-21 — Secuencia atómica para numero_venta
--
-- Contexto: VentaDAO.generarNumeroVenta() calculaba el próximo numero_venta
-- con SELECT MAX(...)+1 sobre la tabla ventas, leído y usado ANTES del
-- INSERT. Dos ventas casi simultáneas pueden leer el mismo MAX (ninguna vio
-- todavía el INSERT de la otra) y calcular el mismo numero_venta: la primera
-- que llega a insertar tiene éxito, la segunda choca contra la restricción
-- UNIQUE de numero_venta y su venta entera se pierde (rollback).
-- Reproducido en ejecución real contra MySQL con dos hilos sincronizados.
--
-- Esta tabla reemplaza ese cálculo por un contador dedicado. El UPDATE
-- valor = valor + 1 toma un lock de fila: si dos transacciones lo corren
-- casi al mismo tiempo, la base serializa una detrás de la otra — la
-- segunda ve ya el valor que dejó la primera. Mismo principio que
-- ProductoDAO.restarStockSiAlcanza (UPDATE atómico como mutex), no una
-- tabla @Entity — VentaDAO la consulta con SQL nativo, igual que
-- PermissionManager con permisos/roles_permisos.
--
-- El valor inicial arranca en el último numero_venta ya usado (no en 0),
-- para no reasignar números ya existentes. Idempotente: si la tabla ya
-- existe y tiene su fila, no la toca.

CREATE TABLE IF NOT EXISTS venta_secuencia (
    id INT NOT NULL PRIMARY KEY,
    valor BIGINT NOT NULL
);

-- HAVING (no WHERE ... AND NOT EXISTS) para el guard de idempotencia: esta es
-- una consulta agregada sin GROUP BY, que siempre devuelve una fila aunque el
-- WHERE descarte todas las de ventas. Un NOT EXISTS metido en el WHERE no
-- evita esa fila (se probó en ejecución real: la segunda corrida igual
-- intentaba insertar (1, 0) y chocaba contra la PRIMARY KEY). El HAVING se
-- evalúa sobre la fila ya agregada, y ahí sí filtra el INSERT entero.
INSERT INTO venta_secuencia (id, valor)
SELECT 1, COALESCE(MAX(CAST(SUBSTRING(numero_venta, 3) AS DECIMAL)), 0)
FROM ventas
WHERE numero_venta LIKE 'V-%'
HAVING NOT EXISTS (SELECT 1 FROM venta_secuencia WHERE id = 1);

-- Verificación:
-- SELECT * FROM venta_secuencia;
-- SELECT COALESCE(MAX(CAST(SUBSTRING(numero_venta, 3) AS DECIMAL)), 0) AS ultimo_real
-- FROM ventas WHERE numero_venta LIKE 'V-%';
-- (los dos números tienen que coincidir después de correr esta migración)
