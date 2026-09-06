package com.kiosco.util;

import java.awt.Component;

import javax.swing.JOptionPane;

/**
 * Diálogo único para "dar de baja": desactivar o eliminar definitivamente.
 *
 * Antes cada pantalla preguntaba con botones Sí/No, donde Sí era desactivar y
 * No era BORRAR PARA SIEMPRE. Quien quería decir "no lo desactives, borralo"
 * tocaba No y disparaba el borrado; quien quería salir también tocaba No. Un
 * botón cuyo texto no nombra su acción obliga a leer el cuerpo del mensaje para
 * saber qué hace, y nadie lee el cuerpo de un diálogo.
 *
 * Acá cada botón dice literalmente lo que ejecuta, así que la elección no
 * depende de recordar un mapeo:
 *
 *     [ Desactivar ]  [ Eliminar definitivamente ]  [ Cancelar ]
 *
 * Dos detalles deliberados:
 *
 *  - El foco arranca en "Desactivar", la opción reversible. Si alguien confirma
 *    de memoria con Enter, hace lo recuperable.
 *  - Cerrar con la X o con Escape devuelve {@link Opcion#CANCELAR}. Parece obvio,
 *    pero en ClientesFrame ese caso caía en la rama de borrado: cancelar
 *    terminaba abriendo la confirmación de eliminación permanente.
 *
 * No hay segunda confirmación encadenada: apretar un botón que dice "Eliminar
 * definitivamente" ya es una decisión explícita. Volver a preguntar lo mismo
 * entrena a la gente a confirmar sin leer, que es justo lo que hay que evitar.
 */
public final class DialogoBaja {

    public enum Opcion { DESACTIVAR, ELIMINAR, CANCELAR }

    private static final String TXT_DESACTIVAR = "Desactivar";
    private static final String TXT_ELIMINAR   = "Eliminar definitivamente";
    private static final String TXT_CANCELAR   = "Cancelar";

    private DialogoBaja() {}

    /**
     * @param entidad  qué es, en minúscula y singular: "producto", "cliente".
     * @param nombre   cómo se llama el registro, para que se vea cuál se eligió.
     * @param quePasa  qué implica eliminar en ESTA entidad, en una línea; null si
     *                 no hay nada particular que aclarar.
     */
    public static Opcion preguntar(Component padre, String entidad, String nombre, String quePasa) {
        String extra = (quePasa == null || quePasa.isBlank())
            ? ""
            : "<br><br>" + escapar(quePasa);

        // HTML solo para resaltar lo irreversible. Los botones quedan como texto
        // plano a propósito: pintarlos exige reemplazarlos por JButton y manejar
        // el cierre a mano, y no vale la complejidad.
        String mensaje =
            "<html><body style='width:330px'>"
          + "Elegí qué hacer con " + escapar(entidad) + " <b>" + escapar(nombre) + "</b>."
          + "<br><br><b>Desactivar</b> lo saca de circulación y conserva el historial. "
          + "Se puede revertir."
          + "<br><br><b><font color='#B91C1C'>Eliminar definitivamente</font></b> lo borra "
          + "de la base. No se puede deshacer."
          + extra
          + "</body></html>";

        Object[] opciones = { TXT_DESACTIVAR, TXT_ELIMINAR, TXT_CANCELAR };

        int r = JOptionPane.showOptionDialog(padre, mensaje,
            "Dar de baja " + entidad,
            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
            null, opciones, opciones[0]);   // foco en Desactivar

        return desdeIndice(r);
    }

    /**
     * Traduce el índice que devuelve el diálogo a la acción.
     *
     * Está separado para poder verificarlo sin abrir una ventana: es donde vivía
     * el error que se está corrigiendo, así que conviene que sea comprobable.
     * Cualquier valor que no sea 0 ó 1 —incluido {@code CLOSED_OPTION} (-1), que
     * es lo que llega al cerrar con la X o con Escape— cae en CANCELAR.
     */
    public static Opcion desdeIndice(int r) {
        if (r == 0) return Opcion.DESACTIVAR;
        if (r == 1) return Opcion.ELIMINAR;
        return Opcion.CANCELAR;
    }

    /** El mensaje va como HTML, así que un nombre con &lt; o &amp; lo rompería. */
    private static String escapar(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
