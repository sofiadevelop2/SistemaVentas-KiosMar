package com.kiosco.ui.soporte;

import java.awt.Component;

import javax.swing.JOptionPane;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// La pregunta de "dar de baja", igual en categorías, clientes, productos, proveedores y usuarios.
// [ Desactivar ] [ Eliminar definitivamente ] [ Cancelar ]
// - Desactivar: queda guardado (con su historia) pero no se usa más. Se puede volver atrás.
// - Eliminar: se borra de la base.
// Solo pregunta y devuelve la elección; dar de baja de verdad lo hace la pantalla con su service.
// Detalles pensados:
// - El cursor arranca en "Desactivar" (lo que se puede deshacer): un Enter de memoria no borra nada.
// - Cerrar con la X o con Escape = Cancelar.
// - No pregunta dos veces: repetir la pregunta acostumbra a confirmar sin leer.
//
// Quién lo usa: ListadoAbm.
//
// PALABRAS QUE VAS A VER ACÁ
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public final class DialogoBaja {

    // Lo que eligió el usuario. CANCELAR no debe provocar ningún cambio.
    public enum Opcion { DESACTIVAR, ELIMINAR, CANCELAR }

    // Textos de los botones; el orden en que se muestran es el del arreglo de opciones de preguntar().
    private static final String TXT_DESACTIVAR = "Desactivar";
    private static final String TXT_ELIMINAR   = "Eliminar definitivamente";
    private static final String TXT_CANCELAR   = "Cancelar";

    private DialogoBaja() {}

    // Muestra la pregunta y espera la respuesta.
    // Ejemplo: preguntar(this, "el cliente", "Ana Pérez", null) → "Elegí qué hacer con el cliente
    // Ana Pérez." con [Desactivar] [Eliminar definitivamente] [Cancelar].
    // 1) Armar el mensaje (en negrita el nombre, en rojo lo que no se puede deshacer, y al final la
    //    aclaración de la pantalla, si tiene).
    // 2) Mostrarlo con el cursor en "Desactivar".
    // 3) Devolver lo elegido (cerrar con la X = Cancelar).
    // quePasa = qué pasa al eliminar en esta pantalla, en una línea (null si nada).
    public static Opcion preguntar(Component padre, String entidad, String nombre, String quePasa) {
        String extra = (quePasa == null || quePasa.isBlank())
            ? ""
            : "<br><br>" + escapar(quePasa);

        // 1) El mensaje (con HTML para la negrita y el rojo).
        String mensaje =
            "<html><body style='width:330px'>"
          + "Elegí qué hacer con " + escapar(entidad) + " <b>" + escapar(nombre) + "</b>."
          + "<br><br><b>Desactivar</b> lo saca de circulación y conserva el historial. "
          + "Se puede revertir."
          + "<br><br><b><font color='#B91C1C'>Eliminar definitivamente</font></b> lo borra "
          + "de la base. No se puede deshacer."
          + extra
          + "</body></html>";

        // 2) Mostrarlo.
        Object[] opciones = { TXT_DESACTIVAR, TXT_ELIMINAR, TXT_CANCELAR };

        int respuesta = JOptionPane.showOptionDialog(padre, mensaje,
            "Dar de baja " + entidad,
            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
            null, opciones, opciones[0]);   // foco en Desactivar

        // 3) Lo elegido.
        return desdeIndice(respuesta);
    }

    // Pasa el botón apretado a la opción: 0 = Desactivar, 1 = Eliminar, cualquier otro = Cancelar
    // (cerrar con la X o con Escape da -1).
    // Está aparte para poder probarlo sin abrir una ventana.
    public static Opcion desdeIndice(int fila) {
        if (fila == 0) return Opcion.DESACTIVAR;
        if (fila == 1) return Opcion.ELIMINAR;
        return Opcion.CANCELAR;
    }

    // Un nombre con < o & rompería el mensaje (que es HTML): se cambian por su código.
    // Ejemplo: "Kiosco <Centro>" → "Kiosco &lt;Centro&gt;". Un null queda vacío.
    private static String escapar(String texto) {
        if (texto == null) return "";
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
