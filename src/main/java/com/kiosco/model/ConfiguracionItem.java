package com.kiosco.model;

/**
 * Una opción de configuración del sistema: una clave (por ejemplo {@code dias_plazo_fiado}),
 * su valor guardado como texto y una descripción legible para mostrar en pantalla.
 *
 * <ul>
 *   <li>Es un objeto simple (no es entidad JPA): {@code ConfiguracionDAO} lee la tabla
 *       {@code configuracion} con SQL directo y arma un objeto por fila.</li>
 *   <li>{@code ConfiguracionService.findAll()} devuelve la lista completa; modificar opciones
 *       desde el service exige el permiso {@code CONFIGURACION_SISTEMA}.</li>
 *   <li>El valor es siempre texto: quien lo usa lo convierte al tipo que necesita (número, etc.).</li>
 * </ul>
 */
public class ConfiguracionItem {
    // Nombre único de la opción (identifica la fila en la tabla).
    private String clave;
    // Valor actual, como texto.
    private String valor;
    // Explicación de para qué sirve la opción, apta para mostrar al usuario.
    private String descripcion;

    public void setClave(String clave) {
        this.clave = clave;
    }

    public void setValor(String valor) {
        this.valor = valor;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }
}
