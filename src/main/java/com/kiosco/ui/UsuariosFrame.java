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

/**
 * ABM de usuarios del sistema. La pantalla la arma ListadoAbm; acá va lo propio: columnas
 * (usuario, rol, nombre, email, estado), el diálogo UsuarioDialog y "Reset Pass", que
 * genera una contraseña temporal y la muestra una sola vez.
 *
 * Reglas (las aplica UsuarioService, con el permiso USUARIOS_GESTION): nadie se
 * cambia su propio rol ni se elimina a sí mismo, no se elimina a quien tiene historial (ventas,
 * caja o auditoría), y las contraseñas siguen la política. Desactivar es una baja lógica: el
 * usuario no puede entrar pero conserva su historial.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - UsuariosFrame: Arma la pantalla con el molde ListadoAbm.
 * LÓGICA (lo que hace la pantalla):
 * - textoNuevo: Texto del botón de alta.
 * - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
 * - entidadPlural: Plural del registro, para los mensajes.
 * - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
 * - buscar: Lo que se lista según lo buscado y si se muestran los inactivos.
 * - id: El id del registro.
 * - nombre: El nombre que se muestra en los mensajes.
 * - estaActivo: Si el registro está activo.
 * - accionesEnLaFilaDeFiltros: "Reset Pass": contraseña temporal para el usuario elegido.
 * - accionesExtra: Botones propios de esta pantalla.
 * - nuevo: Botón Nuevo: abre el formulario vacío y guarda con el service.
 * - editar: Edición: se relee por id.
 * - desactivar: Baja lógica: lo marca inactivo con el service.
 * - reactivar: Lo vuelve a activar con el service.
 * - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
 * - resetearPassword: Pide confirmación, genera la contraseña temporal y la muestra una sola vez.
 * - mostrarPasswordTemporal: Muestra la contraseña temporal una sola vez, para copiarla.
 * - ventana: La ventana que contiene esta pantalla, para centrar los diálogos.
 * DISEÑO (cómo se ve):
 * - columnas: Títulos de las columnas de la tabla.
 * - columnaEstado: En qué columna está el Estado.
 * - fila: Los valores de una fila de la tabla.
 * - configurarTabla: Ajustes de la tabla (anchos, cómo se dibujan las columnas).
 */
public class UsuariosFrame extends ListadoAbm<Usuario> {

    private final UsuarioService usuarioService = new UsuarioService();

    /** Arma la pantalla con el molde ListadoAbm. */
    public UsuariosFrame(Usuario usuarioActual) {
        super("Gestión de Usuarios", usuarioActual);
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Texto del botón de alta. */
    @Override protected String textoNuevo() { return "Nuevo Usuario"; }
    /** Cómo se nombra un registro en la pregunta de baja. */
    @Override protected String entidadConArticulo() { return "el usuario"; }
    /** Plural del registro, para los mensajes. */
    @Override protected String entidadPlural() { return "usuarios"; }
    /** Qué implica eliminar, para la pregunta de baja. */
    @Override protected String aclaracionAlEliminar() {
        return "Solo se puede eliminar si no registró ninguna operación (ventas, compras, caja, stock, fiado o auditoría).";
    }

    /** Lo que se lista según lo buscado y si se muestran los inactivos. */
    @Override
    protected List<Usuario> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        List<Usuario> lista = texto.isEmpty() ? usuarioService.findAll() : usuarioService.findByFiltro(texto);
        return lista.stream().filter(usuario -> mostrarInactivos || usuario.isActivo()).collect(Collectors.toList());
    }

    /** El id del registro. */
    @Override protected Integer id(Usuario usuario) { return usuario.getId(); }
    /** El nombre que se muestra en los mensajes. */
    @Override protected String nombre(Usuario usuario) { return usuario.getUsername(); }
    /** Si el registro está activo. */
    @Override protected boolean estaActivo(Usuario usuario) { return usuario.isActivo(); }

    /** "Reset Pass": contraseña temporal para el usuario elegido. */
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; } // sus botones van arriba, en los filtros

    /** Botones propios de esta pantalla. */
    @Override
    protected void accionesExtra() {
        accionDeFila("Reset Pass", this::resetearPassword);
    }

    /** Botón Nuevo: abre el formulario vacío y guarda con el service. */
    @Override
    protected void nuevo() throws SQLException {
        UsuarioDialog dialog = new UsuarioDialog(ventana(), "Nuevo Usuario", null);
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
            Avisos.exito(this, "Usuario creado exitosamente.");
        }
    }

    /**
     * Edición: se relee por id. En edición el diálogo no pide contraseña, así que viene vacía y
     * el service mantiene el hash existente.
     */
    @Override
    protected void editar(Usuario fila) throws SQLException {
        Usuario usuario = usuarioService.findById(fila.getId());
        if (usuario == null) throw new IllegalStateException("No se encontró el usuario.");
        UsuarioDialog dialog = new UsuarioDialog(ventana(), "Editar Usuario", usuario);
        dialog.setVisible(true);
        if (dialog.isConfirmed())
            usuarioService.save(dialog.getUsuario(), dialog.getPasswordIngresado(), usuarioActual);
    }

    /** Baja lógica: lo marca inactivo con el service. */
    @Override protected void desactivar(Usuario usuario) throws SQLException { usuarioService.cambiarEstado(usuario.getId(), false, usuarioActual); }
    /** Lo vuelve a activar con el service. */
    @Override protected void reactivar(Usuario usuario) throws SQLException { usuarioService.cambiarEstado(usuario.getId(), true, usuarioActual); }
    /** Lo borra de la base con el service, si las reglas lo permiten. */
    @Override protected void eliminar(Usuario usuario) throws SQLException { usuarioService.delete(usuario.getId(), usuarioActual); }

    /** Pide confirmación, genera la contraseña temporal y la muestra una sola vez. */
    private void resetearPassword(Usuario usuario) throws SQLException {
        int confirma = JOptionPane.showConfirmDialog(this,
            "Se va a generar una contraseña temporal para \"" + usuario.getUsername() + "\".\n\n" +
            "La contraseña actual dejará de funcionar y el usuario tendrá que\n" +
            "elegir una nueva la próxima vez que entre.\n\n¿Continuar?",
            "Resetear contraseña", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirma != JOptionPane.YES_OPTION) return;
        String temporal = usuarioService.resetearPassword(usuario.getId(), usuarioActual);
        mostrarPasswordTemporal(usuario.getUsername(), temporal);
        recargar();
    }

    /** Muestra la contraseña temporal una sola vez, para copiarla. */
    private void mostrarPasswordTemporal(String username, String temporal) {
        JTextField campo = new JTextField(temporal);
        campo.setEditable(false);
        campo.setFont(Theme.FONT_MONO_GRANDE);
        campo.setHorizontalAlignment(JTextField.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("<html>Contraseña temporal para <b>"
                + Formato.htmlSeguro(username) + "</b>:</html>"),
                  BorderLayout.NORTH);
        panel.add(campo, BorderLayout.CENTER);
        panel.add(new JLabel("<html><i>Anotala o copiala ahora: no se vuelve a mostrar.<br>"
                + "El usuario deberá cambiarla al entrar.</i></html>"), BorderLayout.SOUTH);

        JOptionPane.showMessageDialog(this, panel, "Contraseña temporal generada",
            JOptionPane.INFORMATION_MESSAGE);
        campo.setText("");   // no queda en memoria del componente tras cerrar
    }

    /** La ventana que contiene esta pantalla, para centrar los diálogos. */
    private Window ventana() { return SwingUtilities.getWindowAncestor(this); }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Títulos de las columnas de la tabla. */
    @Override protected String[] columnas() { return new String[]{"Usuario", "Rol", "Nombre", "Email", "Estado"}; }
    /** En qué columna está el Estado. */
    @Override protected int columnaEstado() { return 4; }
    /** Los valores de una fila de la tabla. */
    @Override protected Object[] fila(Usuario usuario) {
        return new Object[]{usuario.getUsername(), usuario.getRol().getNombre(),
            usuario.getNombreCompleto(), usuario.getEmail(), usuario.isActivo()};
    }

    /** Ajustes de la tabla (anchos, cómo se dibujan las columnas). */
    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 100, 100, 150, 150, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
    }
}
