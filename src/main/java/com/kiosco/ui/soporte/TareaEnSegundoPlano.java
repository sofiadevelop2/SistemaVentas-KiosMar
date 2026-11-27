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

// HACE una consulta sin trabar la pantalla y muestra el resultado al terminar.
// Quién lo usa: HistorialCajaFrame, HistorialVentasFrame, ReportesFrame.
public final class TareaEnSegundoPlano {

    private TareaEnSegundoPlano() {}

    // Marca (en el componente dueño) de que ya hay una carga en curso.
    private static final String EN_CURSO = "kiosmar.cargaEnCurso";

    // Hace la consulta en segundo plano y muestra el resultado al terminar.
    // Ej: ejecutar(tabla, "el historial de ventas", () -> service.findByFecha(...), this::llenarTabla).
    // Si falla: sin permiso → el aviso de permiso; cualquier otra cosa (incluida la base caída) →
    // "No se pudieron cargar el historial de ventas...".
    // dueno = parte de la pantalla que pide la carga (para el cursor y los avisos)
    // consulta = lo que se hace fuera de la pantalla (sin tocar componentes)
    // mostrar = qué se hace con el resultado, en la pantalla
    public static <T> void ejecutar(JComponent dueno, String queSeCarga, Callable<T> consulta, Consumer<T> mostrar) {
        ejecutar(dueno, consulta, mostrar, e -> {
            if (e instanceof SinPermisoException) UiErrores.sinPermiso(dueno, (SinPermisoException) e);
            else UiErrores.carga(dueno, queSeCarga, e);
        });
    }

    // Igual, pero la pantalla decide qué hacer si falla (recibe el error original).
    // 1) Si ya hay una carga en curso para esa pantalla, no hace nada y devuelve false (un doble clic
    //    en "Buscar" no busca dos veces).
    // 2) Pone el cursor de espera.
    // 3) Corre la consulta en otro hilo.
    // 4) Al terminar: saca el cursor y muestra el resultado; si falló (o falla al mostrar), avisa.
    public static <T> boolean ejecutar(JComponent dueno, Callable<T> consulta, Consumer<T> mostrar,
                                       Consumer<Exception> alFallar) {
        // 1) ¿Ya hay una en curso?
        if (Boolean.TRUE.equals(dueno.getClientProperty(EN_CURSO))) return false;
        dueno.putClientProperty(EN_CURSO, Boolean.TRUE);
        // 2) Cursor de espera.
        Component ventana = ventanaDe(dueno);
        ventana.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        // 3) En otro hilo.
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return consulta.call();
            }

            @Override
            protected void done() {
                // 4) Terminó: mostrar o avisar.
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

    // La ventana que contiene al componente (la interna, o si no la principal), para ponerle el cursor de espera.
    private static Component ventanaDe(JComponent componente) {
        Component interna = SwingUtilities.getAncestorOfClass(JInternalFrame.class, componente);
        if (interna != null) return interna;
        Component raiz = SwingUtilities.getRoot(componente);
        return raiz != null ? raiz : componente;
    }
}
