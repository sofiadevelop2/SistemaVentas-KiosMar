package com.kiosco.ui;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.ListadoAbm;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Window;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.*;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la pantalla de usuarios: crear, editar, dar de baja y resetear contraseña.
//
// Ejemplo: elegir a Lucía → "Reset Pass" → muestra una contraseña provisoria una sola vez.
// La pantalla la arma ListadoAbm; acá van las columnas, UsuarioDialog y "Reset Pass".
// Reglas (UsuarioService, permiso USUARIOS_GESTION): nadie se cambia su propio rol ni se borra a
// sí mismo; quien tiene historia no se borra (se da de baja: no entra, pero queda su historia).
//
// Mapa del archivo:
// - UsuariosFrame: Arma la pantalla con el molde ListadoAbm.
// LÓGICA (lo que hace la pantalla):
// - textoNuevo: Texto del botón de alta.
// - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
// - entidadPlural: Plural del registro, para los mensajes.
// - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
// - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
// - id: El id del registro.
// - nombre: El nombre que se muestra en los mensajes.
// - estaActivo: Si el registro está activo.
// - accionesEnLaFilaDeFiltros: Los botones propios de esta pantalla van arriba, en la fila de
//   filtros.
// - accionesExtra: Botón propio: "Reset Pass", que genera una contraseña temporal para el usuario
//   elegido.
// - nuevo: Botón Nuevo.
// - editar: Botón Editar.
// - desactivar: Baja lógica: lo marca inactivo con el service.
// - reactivar: Lo vuelve a activar con el service.
// - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
// - resetearPassword: Botón "Reset Pass".
// - mostrarPasswordTemporal: Muestra la contraseña temporal una sola vez, para copiarla.
// - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
// DISEÑO (cómo se ve):
// - columnas: Títulos de las columnas de la tabla.
// - columnaEstado: En qué columna está el Estado.
// - fila: Los datos de una fila.
// - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JTable: una tabla con filas y columnas.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// ═══════════════════════════════════════════════════════════════════════════════
public class UsuariosFrame extends ListadoAbm<Usuario> {

    private final UsuarioService usuarioService = new UsuarioService();

    // Arma la pantalla con el molde ListadoAbm.
    // 1) El molde recibe el título y quién usa la pantalla (para los permisos).
    // 2) construir() arma todo: filtros, botones y tabla, llamando a los métodos de abajo.
    public UsuariosFrame(Usuario usuarioActual) {
        // 1) Título y usuario.
        super("Gestión de Usuarios", usuarioActual);
        // 2) Armar la pantalla.
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Texto del botón de alta.
    @Override protected String textoNuevo() { return "Nuevo Usuario"; }
    // Cómo se nombra un registro en la pregunta de baja.
    @Override protected String entidadConArticulo() { return "el usuario"; }
    // Plural del registro, para los mensajes.
    @Override protected String entidadPlural() { return "usuarios"; }
    // Qué implica eliminar, para la pregunta de baja.
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no registró ninguna operación (ventas, compras, caja, stock, fiado o auditoría).";
    }

    // Lo que se lista según lo buscado y si se muestran los inactivos.
    // 1) Sin texto: todos los usuarios; con texto: los que coinciden.
    // 2) Quedarse con los activos, salvo que esté tildado "Mostrar Inactivos".
    @Override
    protected List<Usuario> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        // 1) Todos o los que coinciden con lo buscado.
        List<Usuario> lista = texto.isEmpty() ? usuarioService.findAll() : usuarioService.findByFiltro(texto);
        // 2) Solo activos, salvo que se pidan también los inactivos.
        return lista.stream().filter(usuario -> mostrarInactivos || usuario.isActivo()).collect(Collectors.toList());
    }

    // El id del registro.
    @Override protected Integer id(Usuario usuario) { return usuario.getId(); }
    // El nombre que se muestra en los mensajes.
    @Override protected String nombre(Usuario usuario) { return usuario.getUsername(); }
    // Si el registro está activo.
    @Override protected boolean estaActivo(Usuario usuario) { return usuario.isActivo(); }

    // Los botones propios de esta pantalla van arriba, en la fila de filtros.
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; }

    // Botón propio: "Reset Pass", que genera una contraseña temporal para el usuario elegido.
    @Override
    protected void accionesExtra() {
        accionDeFila("Reset Pass", this::resetearPassword);
    }

    // Botón Nuevo.
    // 1) Abrir el formulario vacío (UsuarioDialog con null = alta).
    // 2) Si se confirmó, guardar con UsuarioService (controla permiso, datos repetidos y la
    //    contraseña) y avisar.
    @Override
    protected void nuevo() throws SQLException {
        // 1) Formulario vacío.
        UsuarioDialog dialog = new UsuarioDialog(ventana(), "Nuevo Usuario", null);
        dialog.setVisible(true);
        // 2) Guardar y avisar.
        if (dialog.isConfirmed()) {
            usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
            Avisos.exito(this, "Usuario creado exitosamente.");
        }
    }

    // Botón Editar.
    // 1) Volver a leer el usuario de la base por su id (la fila de la tabla puede estar vieja).
    // 2) Abrir el formulario con sus datos. En edición no se pide contraseña: viene vacía y el
    //    service mantiene la que tenía.
    // 3) Si se confirmó, guardar con UsuarioService.
    @Override
    protected void editar(Usuario fila) throws SQLException {
        // 1) Releer de la base.
        Usuario usuario = usuarioService.findById(fila.getId());
        if (usuario == null) throw new IllegalStateException("No se encontró el usuario.");
        // 2) Formulario con los datos.
        UsuarioDialog dialog = new UsuarioDialog(ventana(), "Editar Usuario", usuario);
        dialog.setVisible(true);
        // 3) Guardar.
        if (dialog.isConfirmed())
            usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
    }

    // Baja lógica: lo marca inactivo con el service.
    @Override protected void desactivar(Usuario usuario) throws SQLException { usuarioService.cambiarEstado(usuario.getId(), false, usuarioActual); }
    // Lo vuelve a activar con el service.
    @Override protected void reactivar(Usuario usuario) throws SQLException { usuarioService.cambiarEstado(usuario.getId(), true, usuarioActual); }
    // Lo borra de la base con el service, si las reglas lo permiten.
    @Override protected void eliminar(Usuario usuario) throws SQLException { usuarioService.delete(usuario.getId(), usuarioActual); }

    // Botón "Reset Pass".
    // 1) Pedir confirmación: la contraseña actual deja de funcionar.
    // 2) Generar la contraseña temporal con UsuarioService (controla el permiso y queda en Logs).
    // 3) Mostrarla una sola vez y recargar la lista.
    private void resetearPassword(Usuario usuario) throws SQLException {
        // 1) Confirmación.
        int confirma = JOptionPane.showConfirmDialog(this,
            "Se va a generar una contraseña temporal para \"" + usuario.getUsername() + "\".\n\n" +
            "La contraseña actual dejará de funcionar y el usuario tendrá que\n" +
            "elegir una nueva la próxima vez que entre.\n\n¿Continuar?",
            "Resetear contraseña", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirma != JOptionPane.YES_OPTION) return;
        // 2) Generar la temporal.
        String temporal = usuarioService.resetearPassword(usuario.getId(), usuarioActual);
        // 3) Mostrarla y recargar.
        mostrarPasswordTemporal(usuario.getUsername(), temporal);
        recargar();
    }

    // Muestra la contraseña temporal una sola vez, para copiarla.
    // 1) Un campo de solo lectura, con letra grande, que tiene la contraseña.
    // 2) Un panel con el aviso arriba, el campo al medio y la aclaración abajo.
    // 3) Mostrarlo y, al cerrar, borrar el texto del campo para que no quede en memoria.
    private void mostrarPasswordTemporal(String username, String temporal) {
        // 1) Campo con la contraseña.
        JTextField campo = new JTextField(temporal);
        campo.setEditable(false);
        campo.setFont(Theme.FONT_MONO_GRANDE);
        campo.setHorizontalAlignment(JTextField.CENTER);

        // 2) Panel: aviso, campo y aclaración.
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("<html>Contraseña temporal para <b>"
                + Formato.htmlSeguro(username) + "</b>:</html>"),
                  BorderLayout.NORTH);
        panel.add(campo, BorderLayout.CENTER);
        panel.add(new JLabel("<html><i>Anotala o copiala ahora: no se vuelve a mostrar.<br>"
                + "El usuario deberá cambiarla al entrar.</i></html>"), BorderLayout.SOUTH);

        // 3) Mostrar y, al cerrar, borrar.
        JOptionPane.showMessageDialog(this, panel, "Contraseña temporal generada",
            JOptionPane.INFORMATION_MESSAGE);
        campo.setText("");
    }

    // La ventana que contiene esta pantalla, para centrar los diálogos.
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Títulos de las columnas de la tabla.
    @Override protected String[] columnas() { return new String[]{"Usuario", "Rol", "Nombre", "Email", "Estado"}; }
    // En qué columna está el Estado.
    @Override protected int columnaEstado() { return 4; }
    // Los datos de una fila. Ejemplo: {"rocio", "VENDEDOR", "Rocío Díaz", "", true}.
    @Override protected Object[] fila(Usuario usuario) {
        return new Object[]{usuario.getUsername(), usuario.getRol().getNombre(),
            usuario.getNombreCompleto(), usuario.getEmail(), usuario.isActivo()};
    }

    // Ajustes de la tabla (anchos, cómo se dibujan las columnas).
    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 100, 100, 150, 150, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
    }
}
