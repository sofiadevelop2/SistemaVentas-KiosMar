-- =============================================================================
-- Comprobaciones de coherencia entre módulos (diagnóstico, ronda 2, fase 1)
-- =============================================================================
-- SOLO LEEN: no modifican nada. Se pueden correr sobre la base real desde phpMyAdmin
-- (pestaña SQL, sobre la base elegida). Cada consulta devuelve un nombre y un número:
-- en una base sana TODOS los números dan 0.
--
-- Qué verifican: que el stock de cada producto coincida con sus movimientos, que cada venta
-- cierre con sus renglones y sus pagos, que el fiado coincida con sus movimientos, que las
-- compras cierren con sus renglones y sus pagos, que la caja coincida con sus movimientos, y
-- que no haya combinaciones de estados que el sistema debería impedir.
--
-- Nota: I2 y I9 suponen que la base empezó vacía (stock y deuda desde cero). En una base
-- que se cargó con datos viejos antes de usar el sistema, pueden dar distinto de 0 sin que
-- sea un error.
-- =============================================================================

SELECT 'I1 stock_actual distinto del ultimo movimiento' AS chequeo, COUNT(*) FROM productos p
  JOIN (SELECT producto_id, MAX(id) mid FROM movimientos_stock GROUP BY producto_id) u ON u.producto_id=p.id
  JOIN movimientos_stock m ON m.id=u.mid WHERE m.stock_nuevo <> p.stock_actual;
SELECT 'I2 stock_actual distinto de entradas-salidas', COUNT(*) FROM productos p
  WHERE p.stock_actual <> (SELECT COALESCE(SUM(CASE WHEN tipo_movimiento='ENTRADA' THEN cantidad ELSE -cantidad END),0) FROM movimientos_stock m WHERE m.producto_id=p.id);
SELECT 'I3 cadena de stock cortada (anterior != nuevo previo)', COUNT(*) FROM movimientos_stock m
  JOIN movimientos_stock p ON p.id=(SELECT MAX(id) FROM movimientos_stock x WHERE x.producto_id=m.producto_id AND x.id<m.id)
  WHERE m.stock_anterior<>p.stock_nuevo;
SELECT 'I4 subtotal de detalle != cantidad*precio*(1-desc)', COUNT(*) FROM venta_detalles
  WHERE ABS(subtotal - ROUND(cantidad*precio_unitario*(1-COALESCE(descuento_porcentaje,0)/100),2))>0.01;
SELECT 'I5 venta activa sin devolucion: total != pagos', COUNT(*) FROM ventas v
  WHERE v.estado_venta='ACTIVA' AND NOT EXISTS(SELECT 1 FROM venta_detalles d WHERE d.venta_id=v.id AND d.cantidad_devuelta>0)
  AND ABS(v.total_venta - (SELECT COALESCE(SUM(monto),0) FROM venta_pagos p WHERE p.venta_id=v.id))>0.01;
-- I6: el total incluye la deuda vieja cobrada junto con la venta (corregido en la fase R2-3).
SELECT 'I6 venta activa sin devolucion: total != detalles - descuento + deuda vieja cobrada', COUNT(*) FROM ventas v
  WHERE v.estado_venta='ACTIVA' AND NOT EXISTS(SELECT 1 FROM venta_detalles d WHERE d.venta_id=v.id AND d.cantidad_devuelta>0)
  AND ABS(v.total_venta - ((SELECT SUM(subtotal) FROM venta_detalles d WHERE d.venta_id=v.id) - COALESCE(v.descuento,0)
      + (SELECT COALESCE(SUM(monto),0) FROM cc_movimientos m WHERE m.venta_id=v.id AND m.tipo_movimiento='PAGO'
         AND m.descripcion LIKE 'Cobro deuda previa en Venta #%')))>0.01;
SELECT 'I7 salidas de stock por venta != unidades vendidas', ABS((SELECT SUM(cantidad) FROM movimientos_stock WHERE tipo_movimiento='SALIDA') - (SELECT SUM(cantidad) FROM venta_detalles));
SELECT 'I8 cc saldo_deuda != ultimo movimiento', COUNT(*) FROM cuentas_corrientes c
  JOIN (SELECT cc_id, MAX(id) mid FROM cc_movimientos GROUP BY cc_id) u ON u.cc_id=c.id JOIN cc_movimientos m ON m.id=u.mid WHERE m.saldo_nuevo<>c.saldo_deuda;
SELECT 'I9 cc saldo_deuda != deudas - pagos', COUNT(*) FROM cuentas_corrientes c
  WHERE c.saldo_deuda <> (SELECT COALESCE(SUM(CASE WHEN tipo_movimiento='DEUDA' THEN monto ELSE -monto END),0) FROM cc_movimientos m WHERE m.cc_id=c.id);
SELECT 'I10 cadena de cc cortada', COUNT(*) FROM cc_movimientos m
  JOIN cc_movimientos p ON p.id=(SELECT MAX(id) FROM cc_movimientos x WHERE x.cc_id=m.cc_id AND x.id<m.id) WHERE m.saldo_anterior<>p.saldo_nuevo;
SELECT 'I11 compra: total != suma de detalles', COUNT(*) FROM compras c WHERE ABS(c.total_compra-(SELECT COALESCE(SUM(subtotal),0) FROM compra_detalles d WHERE d.compra_id=c.id))>0.01;
SELECT 'I12 compra: saldo_pendiente != total - pagos', COUNT(*) FROM compras c WHERE ABS(c.saldo_pendiente-(c.total_compra-(SELECT COALESCE(SUM(monto),0) FROM compra_pagos p WHERE p.compra_id=c.id)))>0.01;
SELECT 'I13 entradas de stock por compra != unidades compradas', ABS((SELECT COALESCE(SUM(cantidad),0) FROM movimientos_stock WHERE tipo_movimiento='ENTRADA' AND referencia_tipo='COMPRA') - (SELECT SUM(cantidad) FROM compra_detalles));
SELECT 'I14 turno cerrado: monto_ventas != ventas en efectivo del turno', COUNT(*) FROM caja_turnos t WHERE t.estado='CERRADO'
  AND ABS(t.monto_ventas-(SELECT COALESCE(SUM(monto),0) FROM caja_movimientos m WHERE m.caja_turno_id=t.id AND tipo_movimiento='VENTA_EFECTIVO'))>0.01;
SELECT 'I15 turno cerrado: monto_retiros != egresos del turno', COUNT(*) FROM caja_turnos t WHERE t.estado='CERRADO'
  AND ABS(t.monto_retiros-(SELECT COALESCE(SUM(monto),0) FROM caja_movimientos m WHERE m.caja_turno_id=t.id AND tipo_movimiento='EGRESO'))>0.01;
SELECT 'I16 venta fuera del horario de su turno', COUNT(*) FROM ventas v JOIN caja_turnos t ON t.id=v.caja_turno_id
  WHERE v.fecha_venta < t.fecha_apertura OR (t.fecha_cierre IS NOT NULL AND v.fecha_venta > t.fecha_cierre);
SELECT 'I17 numero de venta repetido', COUNT(*)-COUNT(DISTINCT numero_venta) FROM ventas;
SELECT 'I18 venta en efectivo sin su movimiento de caja', COUNT(*) FROM venta_pagos p WHERE p.forma_pago='EFECTIVO'
  AND NOT EXISTS(SELECT 1 FROM caja_movimientos m WHERE m.referencia_id=p.venta_id AND m.tipo_movimiento='VENTA_EFECTIVO');
SELECT 'I19 venta a fiado sin su deuda', COUNT(*) FROM venta_pagos p WHERE p.forma_pago='CUENTA_CORRIENTE'
  AND NOT EXISTS(SELECT 1 FROM cc_movimientos m WHERE m.venta_id=p.venta_id AND m.tipo_movimiento='DEUDA');
SELECT 'I20 stock negativo', COUNT(*) FROM productos WHERE stock_actual<0;
SELECT 'I21 deuda negativa', COUNT(*) FROM cuentas_corrientes WHERE saldo_deuda<0;
SELECT 'I22 deuda por encima del limite', COUNT(*) FROM cuentas_corrientes WHERE limite_credito>0 AND saldo_deuda>limite_credito;
SELECT 'I23 producto activo en categoria inactiva', COUNT(*) FROM productos p JOIN categorias c ON c.id=p.categoria_id WHERE p.activo=1 AND c.activa=0;
SELECT 'I24 producto inactivo con stock', COUNT(*) FROM productos WHERE activo=0 AND stock_actual>0;
SELECT 'I25 cliente inactivo con deuda', COUNT(*) FROM clientes c JOIN cuentas_corrientes cc ON cc.cliente_id=c.id WHERE c.activo=0 AND cc.saldo_deuda>0;
SELECT 'I26 proveedor inactivo con saldo', COUNT(*) FROM proveedores p WHERE p.activo=0 AND EXISTS(SELECT 1 FROM compras c WHERE c.proveedor_id=p.id AND c.saldo_pendiente>0);
SELECT 'I27 mas de un turno abierto', GREATEST(COUNT(*)-1,0) FROM caja_turnos WHERE estado='ABIERTO';
SELECT 'I28 usuario inactivo con turno abierto', COUNT(*) FROM caja_turnos t JOIN usuarios u ON u.id=t.usuario_id WHERE t.estado='ABIERTO' AND u.activo=0;
SELECT 'I29 cliente sin cuenta corriente', COUNT(*) FROM clientes c WHERE NOT EXISTS(SELECT 1 FROM cuentas_corrientes cc WHERE cc.cliente_id=c.id);
SELECT 'I30 venta con cliente_id y nombre distinto', COUNT(*) FROM ventas v JOIN clientes c ON c.id=v.cliente_id WHERE v.cliente_nombre <> CONCAT(c.nombre,' ',c.apellido);
SELECT 'I31 producto sin categoria o costo', COUNT(*) FROM productos WHERE categoria_id IS NULL OR precio_compra IS NULL OR precio_compra<=0;
SELECT 'I32 renglones vendidos por debajo del costo', COUNT(*) FROM venta_detalles d JOIN productos p ON p.id=d.producto_id WHERE d.precio_unitario < p.precio_compra;
