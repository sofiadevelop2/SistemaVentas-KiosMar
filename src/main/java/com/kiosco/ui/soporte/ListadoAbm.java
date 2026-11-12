package com.kiosco.ui.soporte;

import com.kiosco.model.Usuario;
import com.kiosco.service.UsuarioService;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;

/**
 * Molde común de las pantallas de ABM (alta, baja y modificación): Categorías, Proveedores,
 * Usuarios, Clientes y Productos. Todo lo que esas pantallas hacen igual está acá, una sola vez;
 * cambiar un texto, el orden de los botones o cómo se pregunta una baja es tocar este archivo.
 *
 * <p>Es el patrón <b>Template Method</b>: esta clase arma la pantalla y maneja los eventos, y en
 * los pasos que cambian según la pantalla llama a métodos abstractos que cada subclase completa
 * (qué columnas tiene, cómo busca, qué hace "nuevo", cómo se desactiva...).</p>
 *
 * <p>Qué resuelve la base:</p>
 * <ul>
 *   <li>Fila de filtros: "Buscar:" (filtra solo al escribir), Limpiar y "Mostrar Inactivos" (y lo propio de cada
 *       pantalla con {@link #filtrosExtra(JPanel)}).</li>
 *   <li>Botonera: "Nuevo ...", Eliminar (o Reactivar si la fila elegida está inactiva), la ayuda
 *       "(doble clic en una fila para editar)" y las acciones propias de cada pantalla
 *       ({@link #accionDeFila} y {@link #accionDePantalla}).</li>
 *   <li>Tabla: id oculto, columna Estado como etiqueta Activo/Inactivo, filas inactivas con
 *       tinte, botones de fila grises hasta elegir una fila y doble clic para editar.</li>
 *   <li>Orden: lo último cargado arriba (id de mayor a menor). Después de crear o editar, la
 *       fila queda elegida y a la vista, sin tener que buscarla.</li>
 *   <li>Baja: el diálogo único {@link DialogoBaja} (desactivar o eliminar) y el mismo manejo de
 *       errores en todas: sin permiso, regla de negocio o falla.</li>
 * </ul>
 * Las reglas de negocio no están acá: siguen en los services, que la subclase llama.
 *
 * <p>La subclase completa sus campos (por ejemplo el service) en su constructor y después
 * llama a {@link #construir()}.</p>
 *
 * @param <T> lo que se lista (Categoria, Cliente, ...)
 */
public abstract class ListadoAbm<T> extends JInternalFrame {

    /** Usuario logueado; las subclases se lo pasan al service (permisos y auditoría). */
    protected final Usuario usuarioActual;

    protected final JTextField txtBuscar = new JTextField(20);
    protected final JCheckBox chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
    protected JTable tabla;
    private DefaultTableModel modelo;
    /** Lo que muestra cada fila del modelo, en el mismo orden. */
    private final List<T> filas = new ArrayList<>();

    private final BarraResumen botonera = new BarraResumen();
    /** Lado derecho de la fila de filtros, donde algunas pantallas ponen sus botones propios. */
    private JPanel filtrosDerecha;
    /** Si no es null, {@link #accionDeFila}/{@link #accionDePantalla} agregan acá y no en la botonera. */
    private JPanel destinoExtra = null;
    private JButton btnBaja;
    /** Botones que actúan sobre la fila elegida: grises hasta que haya una. */
    private final List<JButton> botonesDeFila = new ArrayList<>();

    protected ListadoAbm(String titulo, Usuario usuarioActual) {
        super(titulo, true, true, true, true);
        this.usuarioActual = usuarioActual;
    }

    // ── Lo que cada pantalla tiene que decir ─────────────────────────────────

    /** Texto del botón de alta: "Nueva Categoría", "Nuevo Cliente". */
    protected abstract String textoNuevo();
    /** Cómo se nombra un registro en el diálogo de baja: "la categoría", "el cliente". */
    protected abstract String entidadConArticulo();
    /** Plural para los mensajes: "categorías", "clientes". */
    protected abstract String entidadPlural();
    /** Títulos de las columnas visibles (el id lo agrega la base, oculto). */
    protected abstract String[] columnas();
    /** Posición de la columna Estado dentro de {@link #columnas()}, o -1 si no tiene. */
    protected abstract int columnaEstado();
    /** Lo que se lista según el texto buscado y si se piden también los inactivos. */
    protected abstract List<T> buscar(String texto, boolean mostrarInactivos) throws SQLException;
    protected abstract Integer id(T item);
    protected abstract String nombre(T item);
    protected abstract boolean estaActivo(T item);
    /** Valores de las columnas visibles, en el orden de {@link #columnas()}. */
    protected abstract Object[] fila(T item);

    protected abstract void nuevo() throws SQLException;
    protected abstract void editar(T item) throws SQLException;
    protected abstract void desactivar(T item) throws SQLException;
    protected abstract void reactivar(T item) throws SQLException;
    protected abstract void eliminar(T item) throws SQLException;

    // ── Ganchos opcionales ───────────────────────────────────────────────────

    /** Qué implica eliminar en esta pantalla, para el diálogo de baja (null = nada que aclarar). */
    protected String aclaracionAlEliminar() { return null; }

    /**
     * Permiso que exige el service para eliminar o reactivar, si es distinto del que abre la
     * pantalla (null = el mismo). Quien no lo tiene no ve el botón Eliminar/Reactivar; igual el
     * service lo vuelve a exigir.
     */
    protected String permisoDeBaja() { return null; }
    /** Para agregar filtros propios (por ejemplo, un combo) después de "Buscar". */
    protected void filtrosExtra(JPanel filtros) { }
    /** Para agregar botones propios con {@link #accionDeFila} o {@link #accionDePantalla}. */
    protected void accionesExtra() { }
    /** true: los botones propios van a la derecha de la fila de filtros, no a la botonera. */
    protected boolean accionesEnLaFilaDeFiltros() { return false; }
    /** Para ajustar la tabla (anchos, renderers de columnas). En la tabla, el índice 0 es el id oculto. */
    protected void configurarTabla(JTable tabla) { }
    /**
     * Tipo real de una columna visible (índice de {@link #columnas()}), para que se ordene bien:
     * BigDecimal en la plata, Integer en cantidades, LocalDate en fechas. Por defecto, Object.
     */
    protected Class<?> claseDeColumna(int columnaVisible) { return Object.class; }
    /** Fondo de la fila de un registro activo (por ejemplo, alertas de stock). Por defecto, blanco. */
    protected Color fondoDeFila(T item) { return Theme.ROW_BACKGROUND; }

    // ── Armado ───────────────────────────────────────────────────────────────

    /** Arma la pantalla. La subclase lo llama al final de su constructor. */
    protected final void construir() {
        setLayout(new BorderLayout());

        JPanel filtros = armarFiltros();

        armarBotonera();

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(filtros, BorderLayout.NORTH);
        arriba.add(botonera, BorderLayout.CENTER);
        add(arriba, BorderLayout.NORTH);

        crearTabla();
        add(Theme.tablaConEstadoVacio(tabla, "No hay " + entidadPlural() + " para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"" + textoNuevo() + "\""), BorderLayout.CENTER);

        // Eventos de la tabla
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotones());
        tabla.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                T item = seleccionado();
                if (e.getClickCount() == 2 && item != null)
                    ejecutar("guardar los cambios", () -> { editar(item); recargar(); seleccionarPorId(id(item)); });
            }
        });
        actualizarBotones();
        SwingUtilities.invokeLater(this::recargar);
    }

    /**
     * Fila de filtros: búsqueda por texto (instantánea, sin botón Buscar), los filtros propios de
     * la pantalla, Limpiar y "mostrar inactivos". Limpiar deja todo como al abrir.
     */
    private JPanel armarFiltros() {
        // Una sola fila: Buscar, los filtros propios (combos), Limpiar y, seguido, los botones propios
        // de la pantalla (Stock bajo, Ver Historial, ...). Todo en el mismo renglón.
        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBuscar);
        filtrosExtra(filtros);
        JButton btnLimpiar = new JButton("Limpiar");
        filtros.add(btnLimpiar);
        filtrosDerecha = filtros; // los botones propios se agregan en esta misma fila, después de Limpiar

        // Búsqueda instantánea: la lista se filtra sola a medida que se escribe, sin botón "Buscar".
        // Un pequeño retardo evita consultar la base en cada tecla cuando se escribe rápido.
        javax.swing.Timer debounce = new javax.swing.Timer(200, e -> recargar());
        debounce.setRepeats(false);
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });
        txtBuscar.addActionListener(e -> recargar()); // Enter: busca ya, sin esperar el retardo
        // Limpiar deja todo como al abrir: sin texto, sin inactivos y sin los filtros propios.
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            limpiarFiltrosExtra();
            recargar();
        });
        chkMostrarInactivos.addActionListener(e -> recargar());
        return filtros;
    }

    /** Botonera: Nuevo, Eliminar/Reactivar (de ancho fijo), la ayuda y las acciones propias. */
    private void armarBotonera() {
        JButton btnNuevo = new JButton(textoNuevo());
        btnNuevo.addActionListener(e -> ejecutar("crear el registro", this::nuevoYRecargar));
        botonera.agregarAccion(btnNuevo);
        btnBaja = accionDeFila("Eliminar", this::baja);
        // Mismo ancho para "Eliminar" y "Reactivar": el botón no cambia de tamaño ni se corta.
        btnBaja.setText("Reactivar");
        Dimension conReactivar = btnBaja.getPreferredSize();
        btnBaja.setText("Eliminar");
        Dimension conEliminar = btnBaja.getPreferredSize();
        btnBaja.setPreferredSize(new Dimension(Math.max(conReactivar.width, conEliminar.width),
            Math.max(conReactivar.height, conEliminar.height)));
        if (permisoDeBaja() != null && !new UsuarioService().tienePermiso(usuarioActual, permisoDeBaja()))
            btnBaja.setVisible(false);
        botonera.agregarAccion(chkMostrarInactivos); // "Mostrar Inactivos" después de Eliminar
        JLabel ayuda = new JLabel("  (doble clic en una fila para editar)");
        ayuda.setForeground(Theme.TEXT_INACTIVE);
        botonera.agregarAccion(ayuda);
        // Los botones propios van a la fila de filtros (derecha) o a la botonera, según la pantalla.
        destinoExtra = accionesEnLaFilaDeFiltros() ? filtrosDerecha : null;
        accionesExtra();
        destinoExtra = null;
    }

    /**
     * Tabla con la columna 0 = id (oculta), la columna de estado como badge y el renderer que
     * marca las filas inactivas.
     */
    private void crearTabla() {
        String[] visibles = columnas();
        String[] todas = new String[visibles.length + 1];
        todas[0] = "ID";
        System.arraycopy(visibles, 0, todas, 1, visibles.length);
        int colEstado = columnaEstado() >= 0 ? columnaEstado() + 1 : -1;
        modelo = new DefaultTableModel(todas, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int c) {
                if (c == 0) return Integer.class;
                return c == colEstado ? Boolean.class : claseDeColumna(c - 1);
            }
        };
        tabla = new JTable(modelo);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.setDefaultRenderer(Object.class, new RendererDeFila());
        if (colEstado >= 0) tabla.getColumnModel().getColumn(colEstado).setCellRenderer(Theme.badgeRenderer());
        TableColumn colId = tabla.getColumnModel().getColumn(0);
        colId.setMinWidth(0); colId.setMaxWidth(0); colId.setPreferredWidth(0); colId.setWidth(0);
        configurarTabla(tabla);
    }

    /** Para que Limpiar también vuelva atrás los filtros propios de la pantalla. */
    protected void limpiarFiltrosExtra() { }

    /**
     * Agrega un botón que actúa sobre la fila elegida: gris hasta que haya una.
     * @return el botón, por si la pantalla necesita guardarlo
     */
    protected final JButton accionDeFila(String texto, Accion<T> accion) {
        JButton b = new JButton(texto);
        b.addActionListener(e -> {
            T item = seleccionado();
            if (item != null) ejecutar(texto.toLowerCase(), () -> accion.ejecutar(item));
        });
        botonesDeFila.add(b);
        agregarAccionBtn(b);
        b.setEnabled(false);
        return b;
    }

    /** Agrega un botón de pantalla, siempre activo (no depende de la fila elegida). */
    protected final JButton accionDePantalla(String texto, Runnable accion) {
        JButton b = new JButton(texto);
        b.addActionListener(e -> accion.run());
        agregarAccionBtn(b);
        return b;
    }

    /** Agrega el botón al destino actual: la fila de filtros (derecha) o la botonera. */
    private void agregarAccionBtn(JButton b) {
        if (destinoExtra != null) destinoExtra.add(b);
        else botonera.agregarAccion(b);
    }

    /** Acción sobre un registro que puede fallar (la base muestra el error). */
    @FunctionalInterface
    public interface Accion<T> { void ejecutar(T item) throws SQLException; }

    /** Tarea que puede fallar (la base muestra el error). */
    @FunctionalInterface
    protected interface Tarea { void correr() throws SQLException; }

    // ── Comportamiento común ─────────────────────────────────────────────────

    /** Vuelve a consultar y llenar la tabla con los filtros actuales. */
    protected final void recargar() {
        try {
            List<T> lista = new ArrayList<>(buscar(txtBuscar.getText().trim(), chkMostrarInactivos.isSelected()));
            // Lo último cargado arriba: el id crece con cada alta. Se ordena acá, en pantalla, y no en
            // el DAO, para que los combos que eligen (categoría, proveedor) sigan por nombre.
            lista.sort(Comparator.comparing(this::id, Comparator.nullsLast(Comparator.reverseOrder())));
            filas.clear();
            modelo.setRowCount(0);
            for (T item : lista) {
                filas.add(item);
                Object[] visibles = fila(item);
                Object[] todas = new Object[visibles.length + 1];
                todas[0] = id(item);
                System.arraycopy(visibles, 0, todas, 1, visibles.length);
                modelo.addRow(todas);
            }
        } catch (Exception ex) {
            UiErrores.carga(this, "los " + entidadPlural(), ex);
        }
        actualizarBotones();
    }

    /** Lo que está en la fila elegida, o null si no hay ninguna. */
    protected final T seleccionado() {
        int fila = tabla.getSelectedRow();
        if (fila < 0) return null;
        int modelRow = tabla.convertRowIndexToModel(fila);
        return modelRow < filas.size() ? filas.get(modelRow) : null;
    }

    /** Lo que muestra una fila del modelo (índice del modelo, no de la vista), o null. */
    protected final T itemDeFila(int filaModelo) {
        return filaModelo >= 0 && filaModelo < filas.size() ? filas.get(filaModelo) : null;
    }

    /** Botones de fila habilitados solo con una fila elegida; Eliminar pasa a Reactivar si está inactiva. */
    private void actualizarBotones() {
        T item = seleccionado();
        for (JButton b : botonesDeFila) b.setEnabled(item != null);
        String texto = (item != null && !estaActivo(item)) ? "Reactivar" : "Eliminar";
        if (!texto.equals(btnBaja.getText())) {
            btnBaja.setText(texto);
            btnBaja.putClientProperty("FlatLaf.style", null);
            Theme.applyButtonStyle(btnBaja, "Reactivar".equals(texto) ? "positive" : "destructive");
        }
    }

    /** Crea con la pantalla de la subclase y, si se guardó, deja elegida la fila nueva (la de id más alto). */
    private void nuevoYRecargar() throws SQLException {
        Integer antes = idMasAlto();
        nuevo();
        recargar();
        Integer despues = idMasAlto();
        if (despues != null && (antes == null || despues > antes)) seleccionarPorId(despues);
    }

    /** El id más alto entre las filas cargadas, o null si no hay ninguna. */
    private Integer idMasAlto() {
        Integer max = null;
        for (T item : filas) {
            Integer id = id(item);
            if (id != null && (max == null || id > max)) max = id;
        }
        return max;
    }

    /** Elige la fila de ese registro y mueve la tabla hasta ella; si no está en la lista, no hace nada. */
    private void seleccionarPorId(Integer id) {
        if (id == null) return;
        for (int i = 0; i < filas.size(); i++) {
            if (!id.equals(id(filas.get(i)))) continue;
            int vista = tabla.convertRowIndexToView(i);
            if (vista < 0) return; // oculta por un filtro
            tabla.setRowSelectionInterval(vista, vista);
            tabla.scrollRectToVisible(tabla.getCellRect(vista, 0, true));
            return;
        }
    }

    /** Baja con el diálogo único: desactivar o eliminar; con una fila inactiva, reactivar. */
    private void baja(T item) throws SQLException {
        if (!estaActivo(item)) {
            reactivar(item);
            recargar();
            return;
        }
        DialogoBaja.Opcion opcion = DialogoBaja.preguntar(this, entidadConArticulo(), nombre(item),
            aclaracionAlEliminar());
        if (opcion == DialogoBaja.Opcion.DESACTIVAR) desactivar(item);
        else if (opcion == DialogoBaja.Opcion.ELIMINAR) eliminar(item);
        else return;
        recargar();
    }

    /**
     * Corre una acción y muestra el error igual en todas las pantallas: sin permiso, regla de
     * negocio (mensaje del service tal cual) o falla del sistema.
     */
    protected final void ejecutar(String queSeHacia, Tarea tarea) {
        try {
            tarea.correr();
        } catch (Exception ex) {
            UiErrores.operacion(this, queSeHacia, ex);
        }
    }

    /** Filas inactivas con tinte rojizo y texto gris; las activas, con el fondo que diga la pantalla. */
    private final class RendererDeFila extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean sel, boolean foco, int row, int col) {
            Component c = super.getTableCellRendererComponent(t, value, sel, foco, row, col);
            if (!sel) {
                int modelRow = t.convertRowIndexToModel(row);
                T item = modelRow < filas.size() ? filas.get(modelRow) : null;
                boolean activo = item == null || estaActivo(item);
                c.setBackground(activo ? (item != null ? fondoDeFila(item) : Theme.ROW_BACKGROUND) : Theme.FILA_INACTIVA);
                c.setForeground(activo ? Theme.TEXT_PRIMARY : Theme.TEXT_INACTIVE);
            }
            return c;
        }
    }
}
