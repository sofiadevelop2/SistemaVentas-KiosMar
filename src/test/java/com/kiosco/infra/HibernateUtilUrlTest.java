package com.kiosco.infra;

import org.junit.Test;

import static org.junit.Assert.*;

/** Los tiempos máximos de espera se agregan a la URL de MySQL sin pisar los que ya trae. */
public class HibernateUtilUrlTest {

    @Test
    public void urlConParametros_agregaLosDosTiempos() {
        assertEquals("jdbc:mysql://localhost:3306/k?useSSL=false&connectTimeout=5000&socketTimeout=30000",
            HibernateUtil.conTiempoMaximo("jdbc:mysql://localhost:3306/k?useSSL=false", "5000", "30000"));
    }

    @Test
    public void urlSinParametros_empiezaConSignoDePregunta() {
        assertEquals("jdbc:mysql://localhost/k?connectTimeout=5000&socketTimeout=30000",
            HibernateUtil.conTiempoMaximo("jdbc:mysql://localhost/k", "5000", "30000"));
    }

    @Test
    public void respetaLoQueYaConfiguroElUsuario() {
        String url = "jdbc:mysql://localhost/k?socketTimeout=60000&connectTimeout=2000";
        assertEquals(url, HibernateUtil.conTiempoMaximo(url, "5000", "30000"));
    }

    @Test
    public void otrasBasesNoSeTocan() {
        String h2 = "jdbc:h2:mem:test;MODE=MySQL";
        assertEquals(h2, HibernateUtil.conTiempoMaximo(h2, "5000", "30000"));
    }

    /** En los tests (H2 en memoria) no hay servidor que pueda caerse: el ping siempre da true. */
    @Test
    public void ping_conBaseQueNoEsMySQL_daTrue() {
        System.setProperty("kiosco.env", "test");
        assertTrue(HibernateUtil.baseResponde());
    }

    /** Los datos de conexión se entregan como copia: modificarla no cambia los de la aplicación. */
    @Test
    public void propiedadesConexion_esUnaCopia() {
        System.setProperty("kiosco.env", "test");
        java.util.Properties a = HibernateUtil.propiedadesConexion();
        String url = a.getProperty("db.url");
        a.setProperty("db.url", "jdbc:otra");
        assertEquals(url, HibernateUtil.propiedadesConexion().getProperty("db.url"));
    }
}
