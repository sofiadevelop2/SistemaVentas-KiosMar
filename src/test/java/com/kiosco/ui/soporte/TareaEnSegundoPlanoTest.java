package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Cursor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/**
 * Cargas en segundo plano: la consulta no corre en el hilo de la pantalla (que sigue
 * respondiendo), el resultado se muestra en ese hilo, un doble pedido se ignora y los errores
 * llegan con su causa original.
 */
public class TareaEnSegundoPlanoTest {

    @Test
    public void consultaFueraDeLaPantalla_resultadoEnLaPantalla_yLaPantallaSigueRespondiendo() throws Exception {
        JPanel dueno = new JPanel();
        AtomicBoolean consultaEnEdt = new AtomicBoolean(true);
        AtomicBoolean mostrarEnEdt = new AtomicBoolean(false);
        AtomicReference<String> mostrado = new AtomicReference<>();
        CountDownLatch liberar = new CountDownLatch(1);
        CountDownLatch terminado = new CountDownLatch(1);

        SwingUtilities.invokeAndWait(() -> TareaEnSegundoPlano.ejecutar(dueno,
            () -> { consultaEnEdt.set(SwingUtilities.isEventDispatchThread()); liberar.await(5, TimeUnit.SECONDS); return "datos"; },
            r -> { mostrarEnEdt.set(SwingUtilities.isEventDispatchThread()); mostrado.set(r); terminado.countDown(); },
            e -> fail("No debía fallar: " + e)));

        // Mientras la consulta sigue "tardando", la pantalla atiende otras tareas.
        AtomicBoolean pantallaResponde = new AtomicBoolean(false);
        SwingUtilities.invokeAndWait(() -> pantallaResponde.set(true));
        assertTrue(pantallaResponde.get());
        assertNull("Todavía no terminó", mostrado.get());

        liberar.countDown();
        assertTrue(terminado.await(5, TimeUnit.SECONDS));
        assertFalse("La consulta no corre en la pantalla", consultaEnEdt.get());
        assertTrue("El resultado se muestra en la pantalla", mostrarEnEdt.get());
        assertEquals("datos", mostrado.get());
        SwingUtilities.invokeAndWait(() -> assertEquals(Cursor.DEFAULT_CURSOR, dueno.getCursor().getType()));
    }

    @Test
    public void unSegundoPedidoMientrasCarga_seIgnora() throws Exception {
        JPanel dueno = new JPanel();
        CountDownLatch liberar = new CountDownLatch(1);
        CountDownLatch terminado = new CountDownLatch(1);
        AtomicBoolean segundoAceptado = new AtomicBoolean(true);

        SwingUtilities.invokeAndWait(() -> {
            TareaEnSegundoPlano.ejecutar(dueno, () -> { liberar.await(5, TimeUnit.SECONDS); return 1; },
                r -> terminado.countDown(), e -> fail(e.toString()));
            segundoAceptado.set(TareaEnSegundoPlano.ejecutar(dueno, () -> 2, r -> fail("No debía correr"), e -> fail(e.toString())));
        });
        assertFalse("El doble clic no lanza otra consulta", segundoAceptado.get());
        liberar.countDown();
        assertTrue(terminado.await(5, TimeUnit.SECONDS));

        // Terminada la primera, se puede volver a cargar.
        CountDownLatch otra = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> assertTrue(
            TareaEnSegundoPlano.ejecutar(dueno, () -> 3, r -> otra.countDown(), e -> fail(e.toString()))));
        assertTrue(otra.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void unErrorLlegaConSuCausaOriginal() throws Exception {
        JPanel dueno = new JPanel();
        AtomicReference<Exception> recibido = new AtomicReference<>();
        CountDownLatch fallo = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> TareaEnSegundoPlano.ejecutar(dueno,
            () -> { throw new java.sql.SQLException("Communications link failure", "08S01"); },
            r -> fail("No debía mostrar nada"),
            e -> { recibido.set(e); fallo.countDown(); }));
        assertTrue(fallo.await(5, TimeUnit.SECONDS));
        assertTrue(recibido.get() instanceof java.sql.SQLException);
        assertEquals(com.kiosco.util.MensajesDeError.SIN_CONEXION, com.kiosco.util.MensajesDeError.siEsFalloDeConexion(recibido.get()));
    }
}
