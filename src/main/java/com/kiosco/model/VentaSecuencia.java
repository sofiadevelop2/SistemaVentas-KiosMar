package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// El contador de números de venta: una sola fila con el último número dado.
// Ejemplo: valor 124 → la próxima venta es la V-00000125.
// VentaDAO la lee bloqueada, así dos ventas a la vez nunca reciben el mismo número.
// (Entidad: una clase que es una tabla de la base; cada objeto es una fila.)
//
// Quién lo usa:
//   - VentaDAO (lee y guarda en la base).
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Id: la columna que identifica cada fila (el número único, id).
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "venta_secuencia")
public class VentaSecuencia {

    // Id de la única fila de la tabla.
    public static final int UNICA = 1;

    // Sin @GeneratedValue: la fila la crea la migración con id 1.
    @Id
    @Column(name = "id")
    private Integer id;

    // Último número de venta entregado.
    @Column(name = "valor", nullable = false)
    private Long valor;

    // Constructor vacío: lo usa Hibernate para armar el objeto cuando lee una fila de la base.
    public VentaSecuencia() {}

    // Avanza el contador y devuelve el número que le toca a la venta nueva.
    public long siguiente() {
        valor = valor + 1;
        return valor;
    }
}
