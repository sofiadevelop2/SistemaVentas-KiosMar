package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;

// CUENTA los números de venta: guarda el último número dado.
// Ej: valor 124 → la próxima venta es la V-00000125.
// VentaDAO la lee bloqueada, así dos ventas a la vez nunca reciben el mismo número.
// (Entidad: una clase que es una tabla de la base; cada objeto es una fila.)

// Quién lo usa:
//   - VentaDAO (lee y guarda en la base).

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
