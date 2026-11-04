package com.kiosco.util;

import org.junit.Test;

import java.sql.SQLException;

import static org.junit.Assert.*;

/**
 * Detección de "se cayó la base": el usuario ve un mensaje en castellano y no el texto técnico.
 * El caso de Hibernate es el que se vio en la prueba de corte de MySQL 9.1 (antes no se
 * detectaba porque la clase se llama JDBCConnectionException, en mayúsculas).
 */
public class MensajesDeErrorTest {

    @Test
    public void jdbcConnectionExceptionDeHibernate_esFalloDeConexion() {
        Exception e = new RuntimeException("Error en findTurnoActivo",
            new org.hibernate.exception.JDBCConnectionException("could not extract ResultSet",
                new SQLException("Communications link failure", "08S01")));
        assertEquals(MensajesDeError.SIN_CONEXION, MensajesDeError.siEsFalloDeConexion(e));
    }

    @Test
    public void sqlStateDeConexion_esFalloDeConexion() {
        Exception e = new SQLException("Error al guardar", new SQLException("Connection refused", "08001"));
        assertEquals(MensajesDeError.SIN_CONEXION, MensajesDeError.siEsFalloDeConexion(e));
    }

    @Test
    public void tiempoAgotado_esFalloDeConexion() {
        Exception e = new RuntimeException(new java.net.SocketTimeoutException("Read timed out"));
        assertEquals(MensajesDeError.SIN_CONEXION, MensajesDeError.siEsFalloDeConexion(e));
    }

    @Test
    public void errorDeNegocioODeDatos_noSeConfundeConConexion() {
        assertNull(MensajesDeError.siEsFalloDeConexion(new IllegalStateException("Caja cerrada")));
        assertNull(MensajesDeError.siEsFalloDeConexion(new SQLException("Duplicate entry", "23000")));
        assertNull(MensajesDeError.siEsFalloDeConexion(null));
    }

    /**
     * Con la base caída, PermissionManager no puede leer el permiso y lo niega: el usuario no
     * tiene que ver "Acción no autorizada" sino el aviso de conexión. Con la base andando, un
     * rechazo es un rechazo real.
     */
    @Test
    public void rechazoPorPermiso_conBaseCaida_muestraAvisoDeConexion() {
        com.kiosco.constants.SinPermisoException e =
            new com.kiosco.constants.SinPermisoException("CAJA_MOVIMIENTOS", "No tiene permiso para registrar movimientos de caja.");
        assertEquals(MensajesDeError.SIN_CONEXION, MensajesDeError.sinPermiso(e, false));
        assertEquals("Acción no autorizada: No tiene permiso para registrar movimientos de caja.",
            MensajesDeError.sinPermiso(e, true));
    }
}
