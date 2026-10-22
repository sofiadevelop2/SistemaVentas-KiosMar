package com.kiosco.util;

import org.junit.Test;

import java.sql.SQLException;

import static org.junit.Assert.*;

/**
 * Detección de "se cayó la base": el usuario ve un mensaje en castellano y no el texto técnico.
 * El caso de Hibernate es el que se vio en la prueba de corte de MySQL 9.1 (antes no se
 * detectaba porque la clase se llama JDBCConnectionException, en mayúsculas).
 */
public class UiErroresConexionTest {

    @Test
    public void jdbcConnectionExceptionDeHibernate_esFalloDeConexion() {
        Exception e = new RuntimeException("Error en findTurnoActivo",
            new org.hibernate.exception.JDBCConnectionException("could not extract ResultSet",
                new SQLException("Communications link failure", "08S01")));
        assertEquals(UiErrores.MENSAJE_SIN_CONEXION, UiErrores.mensajeSiEsFalloDeConexion(e));
    }

    @Test
    public void sqlStateDeConexion_esFalloDeConexion() {
        Exception e = new SQLException("Error al guardar", new SQLException("Connection refused", "08001"));
        assertEquals(UiErrores.MENSAJE_SIN_CONEXION, UiErrores.mensajeSiEsFalloDeConexion(e));
    }

    @Test
    public void tiempoAgotado_esFalloDeConexion() {
        Exception e = new RuntimeException(new java.net.SocketTimeoutException("Read timed out"));
        assertEquals(UiErrores.MENSAJE_SIN_CONEXION, UiErrores.mensajeSiEsFalloDeConexion(e));
    }

    @Test
    public void errorDeNegocioODeDatos_noSeConfundeConConexion() {
        assertNull(UiErrores.mensajeSiEsFalloDeConexion(new IllegalStateException("Caja cerrada")));
        assertNull(UiErrores.mensajeSiEsFalloDeConexion(new SQLException("Duplicate entry", "23000")));
        assertNull(UiErrores.mensajeSiEsFalloDeConexion(null));
    }
}
