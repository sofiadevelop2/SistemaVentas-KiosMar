package com.kiosco.ui.soporte;

import java.awt.Component;

import javax.swing.JOptionPane;

/**
 * Diálogo único para "dar de baja": desactivar o eliminar definitivamente. Lo usan las
 * pantallas de categorías, clientes, productos, proveedores y usuarios, así la pregunta es la
 * misma en todo el sistema.
 *
 * Esta clase sólo pregunta y devuelve la elección ({@link Opcion}); quien la llama (la pantalla
 * y su service) es quien desactiva o elimina de verdad y valida los permisos.
 *
 * Desactivar marca el registro como inactivo y conserva el historial (ventas, compras, etc.
 * que lo mencionan); eliminar lo borra de la base.
 *
 * Cada botón dice literalmente lo que ejecuta, para que la elección no dependa de
 * recordar qué significa "Sí" o "No":
 *
 *     [ Desactivar ]  [ Eliminar definitivamente ]  [ Cancelar ]
 *
 * Decisiones deliberadas:
 *
 *  - El foco arranca en "Desactivar", la opción reversible: si alguien confirma
 *    de memoria con Enter, hace lo recuperable.
 *  - Cerrar con la X o con Escape devuelve {@link Opcion#CANCELAR}, nunca una acción
 *    destructiva.
 *  - No hay segunda confirmación encadenada: apretar "Eliminar definitivamente" ya es
 *    una decisión explícita, y repetir la pregunta entrena a confirmar sin leer.
 */
public final class DialogoBaja {

    /** Lo que eligió el usuario. {@code CANCELAR} no debe provocar ningún cambio. */
    public enum Opcion { DESACTIVAR, ELIMINAR, CANCELAR }

    // Textos de los botones; el orden en que se muestran es el del arreglo de opciones de preguntar().
    private static final String TXT_DESACTIVAR = "Desactivar";
    private static final String TXT_ELIMINAR   = "Eliminar definitivamente";
    private static final String TXT_CANCELAR   = "Cancelar";

    private DialogoBaja() {}

    /**
     * Muestra el diálogo modal (bloquea la ventana hasta que se responda) y devuelve la elección.
     * El nombre del registro y la aclaración se escapan antes de armar el HTML del mensaje.
     *
     * @param padre    ventana sobre la que se centra el diálogo
     * @param entidad  qué es, en minúscula y singular: "producto", "cliente".
     * @param nombre   cómo se llama el registro, para que se vea cuál se eligió.
     * @param quePasa  qué implica eliminar en ESTA entidad, en una línea; null si
     *                 no hay nada particular que aclarar.
     * @return la opción elegida; {@link Opcion#CANCELAR} si se cerró el diálogo sin elegir
     */
    public static Opcion preguntar(Component padre, String entidad, String nombre, String quePasa) {
        String extra = (quePasa == null || quePasa.isBlank())
            ? ""
            : "<br><br>" + escapar(quePasa);

        // HTML sólo para resaltar lo irreversible. Los botones quedan como texto plano
        // a propósito: pintarlos exigiría reemplazarlos por JButton y manejar el cierre a mano.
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
     * Está separado para poder probarlo sin abrir una ventana.
     * Cualquier valor que no sea 0 ó 1 —incluido {@code CLOSED_OPTION} (-1), que
     * es lo que llega al cerrar con la X o con Escape— cae en CANCELAR.
     */
    public static Opcion desdeIndice(int r) {
        if (r == 0) return Opcion.DESACTIVAR;
        if (r == 1) return Opcion.ELIMINAR;
        return Opcion.CANCELAR;
    }

    /**
     * El mensaje va como HTML, así que un nombre con &lt; o &amp; lo rompería. Reemplaza esos
     * tres caracteres por sus entidades; un null se trata como texto vacío.
     */
    private static String escapar(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
