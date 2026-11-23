package com.kiosco.ui.soporte;

import com.kiosco.constants.SinPermisoException;

import java.awt.Component;
import java.awt.Cursor;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JInternalFrame;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Hace una consulta sin trabar la pantalla y muestra el resultado al terminar.
 * Ejemplo: en Historial de Ventas, "Buscar" de un año entero no congela la ventana.
 * Swing dibuja y atiende los clics en un solo hilo (el EDT). Si una consulta corre ahí, la
 * ventana se congela mientras dura. Con este ayudante:
 * 1) La consulta corre en otro hilo (SwingWorker) y la ventana sigue respondiendo.
 * 2) Mientras tanto, cursor de espera; un segundo clic en "Buscar" se ignora.
 * 3) El resultado se muestra desde el EDT (el único que puede tocar la pantalla).
 * 4) Si falla, se avisa como en el resto del programa (UiErrores).
 * Regla: dentro de "consulta" no se toca la pantalla (solo services y cuentas); dentro de "mostrar", sí.
 */
public final class TareaEnSegundoPlano {

    private TareaEnSegundoPlano() {}

    /** Marca (en el componente dueño) de que ya hay una carga en curso. */
    private static final String EN_CURSO = "kiosmar.cargaEnCurso";

    /**
     * Corre la consulta en segundo plano. Los errores se muestran con UiErrores: falta
     * de permiso como tal, y cualquier otro (incluida la base caída) como una carga fallida.
     *
     * @param dueno componente de la pantalla que pide la carga (para el cursor y los avisos)
     * @param queSeCarga qué se está cargando, para el aviso de error: "el historial de ventas"
     * @param consulta lo que se ejecuta fuera de la pantalla (sin tocar componentes)
     * @param mostrar lo que se hace con el resultado, en la pantalla
     */
    public static <T> void ejecutar(JComponent dueno, String queSeCarga, Callable<T> consulta, Consumer<T> mostrar) {
        ejecutar(dueno, consulta, mostrar, e -> {
            if (e instanceof SinPermisoException) UiErrores.sinPermiso(dueno, (SinPermisoException) e);
            else UiErrores.carga(dueno, queSeCarga, e);
        });
    }

    /**
     * Igual, con un manejo de errores propio (recibe la causa original, no la envoltura del
     * SwingWorker).
     *
     * @return false si ya había una carga en curso para ese dueño y esta se ignoró
     */
    public static <T> boolean ejecutar(JComponent dueno, Callable<T> consulta, Consumer<T> mostrar,
                                       Consumer<Exception> alFallar) {
        if (Boolean.TRUE.equals(dueno.getClientProperty(EN_CURSO))) return false;
        dueno.putClientProperty(EN_CURSO, Boolean.TRUE);
        Component ventana = ventanaDe(dueno);
        ventana.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return consulta.call();
            }

            @Override
            protected void done() {
                ventana.setCursor(Cursor.getDefaultCursor());
                dueno.putClientProperty(EN_CURSO, null);
                T resultado;
                try {
                    resultado = get();
                } catch (ExecutionException ex) {
                    Throwable causa = ex.getCause();
                    alFallar.accept(causa instanceof Exception ? (Exception) causa : new RuntimeException(causa));
                    return;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                }
                try {
                    mostrar.accept(resultado);
                } catch (RuntimeException ex) {
                    alFallar.accept(ex); // un error al armar la tabla también se informa
                }
            }
        }.execute();
        return true;
    }

    /** La ventana interna (o la principal) que contiene al componente, para poner el cursor. */
    private static Component ventanaDe(JComponent componente) {
        Component interna = SwingUtilities.getAncestorOfClass(JInternalFrame.class, componente);
        if (interna != null) return interna;
        Component raiz = SwingUtilities.getRoot(componente);
        return raiz != null ? raiz : componente;
    }
}
