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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// ARMA las pantallas de alta, baja y modificación (Clientes, Productos, Usuarios...): el molde común.
//
// El molde de las pantallas ABM (alta, baja y modificación): Categorías, Proveedores, Usuarios,
// Clientes y Productos. Lo que hacen igual está acá, una sola vez.
// Ejemplo: en Clientes, "Buscar: ana" filtra solo al escribir; doble clic en una fila la edita.
//
// Es el patrón Template Method: esta clase arma la pantalla y en los pasos que cambian llama a
// métodos que cada pantalla completa (qué columnas, cómo busca, qué hace "Nuevo"...).
//
// Lo que arma:
// - Filtros: "Buscar:", Limpiar y "Mostrar Inactivos" (y lo propio de cada pantalla).
// - Botones: "Nuevo ...", Eliminar (o Reactivar si la fila está inactiva) y los de cada pantalla.
// - Tabla: columna Estado como etiqueta Activo/Inactivo, filas inactivas con otro color, lo
//   último cargado arriba, y después de guardar la fila queda elegida y a la vista.
// - Baja: el mismo DialogoBaja y el mismo manejo de errores en todas.
// Las reglas no están acá: están en los services.
// La pantalla carga sus datos (por ejemplo, su service) en el constructor y después llama a construir().
// T = lo que se lista. Ejemplo: ListadoAbm<Cliente>.
//
// Quién lo usa: CategoriasFrame, ClientesFrame, ProductManagementFrame, ProveedoresFrame, UsuariosFrame.
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public abstract class ListadoAbm<T> extends JInternalFrame {

    // Usuario logueado; las subclases se lo pasan al service (permisos y auditoría).
    protected final Usuario usuarioActual;

    protected final JTextField txtBuscar = new JTextField(20);
    protected final JCheckBox chkMostrarInactivos = new JCheckBox("Mostrar Inactivos");
    protected JTable tabla;
    private DefaultTableModel modelo;
    // Lo que muestra cada fila del modelo, en el mismo orden.
    private final List<T> filas = new ArrayList<>();

    private final BarraResumen botonera = new BarraResumen();
    // Lado derecho de la fila de filtros, donde algunas pantallas ponen sus botones propios.
    private JPanel filtrosDerecha;
    // Si no es null, accionDeFila/accionDePantalla agregan acá y no en la botonera.
    private JPanel destinoExtra = null;
    private JButton btnBaja;
    // Botones que actúan sobre la fila elegida: grises hasta que haya una.
    private final List<JButton> botonesDeFila = new ArrayList<>();

    protected ListadoAbm(String titulo, Usuario usuarioActual) {
        super(titulo, true, true, true, true);
        this.usuarioActual = usuarioActual;
    }

    // ── Lo que cada pantalla tiene que decir ─────────────────────────────────

    // Texto del botón de alta: "Nueva Categoría", "Nuevo Cliente".
    protected abstract String textoNuevo();
    // Cómo se nombra un registro en el diálogo de baja: "la categoría", "el cliente".
    protected abstract String entidadConArticulo();
    // Plural para los mensajes: "categorías", "clientes".
    protected abstract String entidadPlural();
    // Títulos de las columnas visibles (el id lo agrega la base, oculto).
    protected abstract String[] columnas();
    // Posición de la columna Estado dentro de columnas(), o -1 si no tiene.
    protected abstract int columnaEstado();
    // Lo que se lista según el texto buscado y si se piden también los inactivos.
    // Ejemplo: buscar("ana", false) → los clientes activos que tienen "ana" en el nombre.
    protected abstract List<T> buscar(String texto, boolean mostrarInactivos) throws SQLException;
    protected abstract Integer id(T item);
    protected abstract String nombre(T item);
    protected abstract boolean estaActivo(T item);
    // Valores de las columnas visibles, en el orden de columnas().
    // Ejemplo (Clientes): {"Ana", "Pérez", "30111222", "11 5555-1234", "", "Mitre 123", true}.
    protected abstract Object[] fila(T item);

    protected abstract void nuevo() throws SQLException;
    protected abstract void editar(T item) throws SQLException;
    protected abstract void desactivar(T item) throws SQLException;
    protected abstract void reactivar(T item) throws SQLException;
    protected abstract void eliminar(T item) throws SQLException;

    // ── Ganchos opcionales ───────────────────────────────────────────────────

    // Qué implica eliminar en esta pantalla, para el diálogo de baja (null = nada que aclarar).
    protected String aclaracionAlEliminar() { return null; }

    // Permiso que exige el service para eliminar o reactivar, si es distinto del que abre la
    // pantalla (null = el mismo). Quien no lo tiene no ve el botón Eliminar/Reactivar; igual el
    // service lo vuelve a exigir.
    protected String permisoDeBaja() { return null; }
    // Para agregar filtros propios (por ejemplo, un combo) después de "Buscar".
    protected void filtrosExtra(JPanel filtros) { }
    // Para agregar botones propios con accionDeFila o accionDePantalla.
    protected void accionesExtra() { }
    // true: los botones propios van a la derecha de la fila de filtros, no a la botonera.
    protected boolean accionesEnLaFilaDeFiltros() { return false; }
    // Para ajustar la tabla (anchos, renderers de columnas). En la tabla, el índice 0 es el id oculto.
    protected void configurarTabla(JTable tabla) { }
    // Tipo real de una columna visible (índice de columnas()), para que se ordene bien:
    // BigDecimal en la plata, Integer en cantidades, LocalDate en fechas. Por defecto, Object.
    protected Class<?> claseDeColumna(int columnaVisible) { return Object.class; }
    // Fondo de la fila de un registro activo (por ejemplo, alertas de stock). Por defecto, blanco.
    protected Color fondoDeFila(T item) { return Theme.ROW_BACKGROUND; }

    // ── Armado ───────────────────────────────────────────────────────────────

    // Arma la pantalla. La subclase lo llama al final de su constructor.
    // 1) Arriba: la fila de filtros y la botonera.
    // 2) En el medio: la tabla (con un aviso si está vacía, por ejemplo "No hay clientes para mostrar").
    // 3) Al elegir una fila se prenden sus botones; con doble clic se edita.
    // 4) Carga la lista.
    protected final void construir() {
        setLayout(new BorderLayout());

        // 1) Filtros y botonera.
        JPanel filtros = armarFiltros();

        armarBotonera();

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(filtros, BorderLayout.NORTH);
        arriba.add(botonera, BorderLayout.CENTER);
        add(arriba, BorderLayout.NORTH);

        // 2) La tabla.
        crearTabla();
        add(Theme.tablaConEstadoVacio(tabla, "No hay " + entidadPlural() + " para mostrar",
            "Probá limpiar el filtro, o creá uno nuevo con \"" + textoNuevo() + "\""), BorderLayout.CENTER);

        // 3) Elegir una fila y doble clic.
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotones());
        tabla.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                T item = seleccionado();
                if (e.getClickCount() == 2 && item != null)
                    ejecutar("guardar los cambios", () -> { editar(item); recargar(); seleccionarPorId(id(item)); });
            }
        });
        // 4) Cargar la lista.
        actualizarBotones();
        SwingUtilities.invokeLater(this::recargar);
    }

    // La fila de filtros, todo en un renglón: "Buscar:", los filtros propios (por ejemplo, el combo de
    // categoría en Productos), Limpiar y los botones propios.
    // 1) Armar la fila.
    // 2) La búsqueda se hace sola al escribir: espera 200 ms sin teclas para no consultar la base en
    //    cada letra. Ejemplo: escribir "ana" rápido hace una sola búsqueda. Enter busca enseguida.
    // 3) Limpiar deja todo como al abrir: sin texto, sin inactivos y sin los filtros propios.
    private JPanel armarFiltros() {
        // 1) La fila.
        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBuscar);
        filtrosExtra(filtros);
        JButton btnLimpiar = new JButton("Limpiar");
        filtros.add(btnLimpiar);
        filtrosDerecha = filtros; // los botones propios se agregan en esta misma fila, después de Limpiar

        // 2) Buscar al escribir, con 200 ms de espera.
        javax.swing.Timer debounce = new javax.swing.Timer(200, e -> recargar());
        debounce.setRepeats(false);
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });
        txtBuscar.addActionListener(e -> recargar()); // Enter: busca ya, sin esperar el retardo
        // 3) Limpiar.
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkMostrarInactivos.setSelected(false);
            limpiarFiltrosExtra();
            recargar();
        });
        chkMostrarInactivos.addActionListener(e -> recargar());
        return filtros;
    }

    // La botonera.
    // Ejemplo (Usuarios): [Nuevo Usuario] [Eliminar] [Mostrar Inactivos] (doble clic en una fila para editar),
    // y "Reset Pass" arriba, en la fila de filtros.
    // 1) "Nuevo ...".
    // 2) Eliminar, del mismo ancho que "Reactivar" (así no cambia de tamaño al pasar de uno a otro).
    //    Si hace falta un permiso que el usuario no tiene, no se muestra.
    // 3) "Mostrar Inactivos" y la ayuda.
    // 4) Los botones propios de la pantalla, en la botonera o en la fila de filtros.
    private void armarBotonera() {
        // 1) Nuevo.
        JButton btnNuevo = new JButton(textoNuevo());
        btnNuevo.addActionListener(e -> ejecutar("crear el registro", this::nuevoYRecargar));
        botonera.agregarAccion(btnNuevo);
        btnBaja = accionDeFila("Eliminar", this::baja);
        // 2) Eliminar, con el ancho de "Reactivar".
        btnBaja.setText("Reactivar");
        Dimension conReactivar = btnBaja.getPreferredSize();
        btnBaja.setText("Eliminar");
        Dimension conEliminar = btnBaja.getPreferredSize();
        btnBaja.setPreferredSize(new Dimension(Math.max(conReactivar.width, conEliminar.width),
            Math.max(conReactivar.height, conEliminar.height)));
        if (permisoDeBaja() != null && !new UsuarioService().tienePermiso(usuarioActual, permisoDeBaja()))
            btnBaja.setVisible(false);
        // 3) Mostrar Inactivos y la ayuda.
        botonera.agregarAccion(chkMostrarInactivos);
        JLabel ayuda = new JLabel("  (doble clic en una fila para editar)");
        ayuda.setForeground(Theme.TEXT_INACTIVE);
        botonera.agregarAccion(ayuda);
        // 4) Botones propios: a la fila de filtros o a la botonera, según la pantalla.
        destinoExtra = accionesEnLaFilaDeFiltros() ? filtrosDerecha : null;
        accionesExtra();
        destinoExtra = null;
    }

    // La tabla.
    // 1) Columnas: un "ID" escondido adelante (para saber qué registro es cada fila) y las visibles.
    // 2) Nadie escribe en las celdas, y cada columna dice su tipo para ordenar bien (por ejemplo,
    //    $9.000 antes que $10.000, y no por letras).
    // 3) Filas inactivas con otro color, y Estado como etiqueta "Activo"/"Inactivo".
    // 4) La columna ID con ancho 0, y los ajustes propios de la pantalla.
    private void crearTabla() {
        // 1) Columnas, con el ID adelante.
        String[] visibles = columnas();
        String[] todas = new String[visibles.length + 1];
        todas[0] = "ID";
        System.arraycopy(visibles, 0, todas, 1, visibles.length);
        int colEstado = columnaEstado() >= 0 ? columnaEstado() + 1 : -1;
        // 2) Sin edición, con el tipo de cada columna.
        modelo = new DefaultTableModel(todas, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
            @Override public Class<?> getColumnClass(int columna) {
                if (columna == 0) return Integer.class;
                return columna == colEstado ? Boolean.class : claseDeColumna(columna - 1);
            }
        };
        tabla = new JTable(modelo);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // 3) Colores y etiqueta de Estado.
        tabla.setDefaultRenderer(Object.class, new RendererDeFila());
        if (colEstado >= 0) tabla.getColumnModel().getColumn(colEstado).setCellRenderer(Theme.badgeRenderer());
        // 4) ID escondido y ajustes propios.
        TableColumn colId = tabla.getColumnModel().getColumn(0);
        colId.setMinWidth(0); colId.setMaxWidth(0); colId.setPreferredWidth(0); colId.setWidth(0);
        configurarTabla(tabla);
    }

    // Para que Limpiar también vuelva atrás los filtros propios de la pantalla.
    protected void limpiarFiltrosExtra() { }

    // Agrega un botón que actúa sobre la fila elegida: gris hasta que haya una.
    // Ejemplo (Usuarios): accionDeFila("Reset Pass", this::resetearPassword) → con rocio elegida, le pone
    // una contraseña provisoria.
    // Devuelve el botón, por si la pantalla lo necesita después.
    protected final JButton accionDeFila(String texto, Accion<T> accion) {
        JButton boton = new JButton(texto);
        boton.addActionListener(e -> {
            T item = seleccionado();
            if (item != null) ejecutar(texto.toLowerCase(), () -> accion.ejecutar(item));
        });
        botonesDeFila.add(boton);
        agregarAccionBtn(boton);
        boton.setEnabled(false);
        return boton;
    }

    // Agrega un botón de la pantalla, siempre activo (no depende de la fila elegida).
    // Ejemplo (Productos): "Stock bajo".
    protected final JButton accionDePantalla(String texto, Runnable accion) {
        JButton boton = new JButton(texto);
        boton.addActionListener(e -> accion.run());
        agregarAccionBtn(boton);
        return boton;
    }

    // Agrega el botón al destino actual: la fila de filtros (derecha) o la botonera.
    private void agregarAccionBtn(JButton boton) {
        if (destinoExtra != null) destinoExtra.add(boton);
        else botonera.agregarAccion(boton);
    }

    // Acción sobre un registro que puede fallar (la base muestra el error).
    @FunctionalInterface
    public interface Accion<T> { void ejecutar(T item) throws SQLException; }

    // Tarea que puede fallar (la base muestra el error).
    @FunctionalInterface
    protected interface Tarea { void correr() throws SQLException; }

    // ── Comportamiento común ─────────────────────────────────────────────────

    // Vuelve a buscar y llena la tabla con los filtros de ahora.
    // 1) Buscar (con el texto y "Mostrar Inactivos").
    // 2) Ordenar: lo último cargado arriba (el id más alto primero). Se ordena acá y no en la base, para
    //    que los combos (categoría, proveedor) sigan por nombre.
    // 3) Llenar la tabla: cada fila con su id escondido adelante.
    // Si falla, avisa "No se pudieron cargar los clientes..." y la tabla queda como estaba.
    protected final void recargar() {
        try {
            // 1) Buscar.
            List<T> lista = new ArrayList<>(buscar(txtBuscar.getText().trim(), chkMostrarInactivos.isSelected()));
            // 2) Lo último cargado arriba.
            lista.sort(Comparator.comparing(this::id, Comparator.nullsLast(Comparator.reverseOrder())));
            // 3) Llenar la tabla.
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

    // Lo que está en la fila elegida, o null si no hay ninguna.
    protected final T seleccionado() {
        int fila = tabla.getSelectedRow();
        if (fila < 0) return null;
        int modelRow = tabla.convertRowIndexToModel(fila);
        return modelRow < filas.size() ? filas.get(modelRow) : null;
    }

    // Lo que muestra una fila del modelo (índice del modelo, no de la vista), o null.
    protected final T itemDeFila(int filaModelo) {
        return filaModelo >= 0 && filaModelo < filas.size() ? filas.get(filaModelo) : null;
    }

    // Prende los botones de fila solo si hay una elegida. Con una inactiva, "Eliminar" pasa a
    // "Reactivar" (y a verde).
    // Ejemplo: se elige un cliente dado de baja → el botón dice "Reactivar".
    private void actualizarBotones() {
        T item = seleccionado();
        for (JButton boton : botonesDeFila) boton.setEnabled(item != null);
        String texto = (item != null && !estaActivo(item)) ? "Reactivar" : "Eliminar";
        if (!texto.equals(btnBaja.getText())) {
            btnBaja.setText(texto);
            btnBaja.putClientProperty("FlatLaf.style", null);
            Theme.applyButtonStyle(btnBaja, "Reactivar".equals(texto) ? "positive" : "destructive");
        }
    }

    // "Nuevo": abre la ventana de alta y, si se guardó, deja elegida la fila nueva.
    // Ejemplo: se crea "Kiosco Don Pepe" como proveedor → aparece arriba y ya elegido.
    // La nueva se reconoce porque su id es el más alto.
    private void nuevoYRecargar() throws SQLException {
        Integer antes = idMasAlto();
        nuevo();
        recargar();
        Integer despues = idMasAlto();
        if (despues != null && (antes == null || despues > antes)) seleccionarPorId(despues);
    }

    // El id más alto entre las filas cargadas, o null si no hay ninguna.
    private Integer idMasAlto() {
        Integer max = null;
        for (T item : filas) {
            Integer id = id(item);
            if (id != null && (max == null || id > max)) max = id;
        }
        return max;
    }

    // Elige la fila de ese registro y mueve la tabla hasta ella. Si no está en la lista (por ejemplo,
    // porque el filtro la oculta), no hace nada.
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

    // El botón Eliminar / Reactivar.
    // 1) Si está inactivo: reactivarlo.
    // 2) Si está activo: preguntar con DialogoBaja (Desactivar, Eliminar o Cancelar) y hacer lo elegido.
    //    Ejemplo: "Elegí qué hacer con el cliente Ana Pérez."
    // 3) Recargar la lista.
    private void baja(T item) throws SQLException {
        // 1) Inactivo: reactivar.
        if (!estaActivo(item)) {
            reactivar(item);
            recargar();
            return;
        }
        // 2) Activo: preguntar y hacer lo elegido.
        DialogoBaja.Opcion opcion = DialogoBaja.preguntar(this, entidadConArticulo(), nombre(item),
            aclaracionAlEliminar());
        if (opcion == DialogoBaja.Opcion.DESACTIVAR) desactivar(item);
        else if (opcion == DialogoBaja.Opcion.ELIMINAR) eliminar(item);
        else return;
        recargar();
    }

    // Hace la acción y, si falla, avisa igual en todas las pantallas (con UiErrores): sin permiso,
    // una regla del negocio (el mensaje del service tal cual) o un error del sistema.
    // Ejemplo: ejecutar("crear el registro", ...) con un nombre repetido → "Ya existe una categoría con ese nombre."
    protected final void ejecutar(String queSeHacia, Tarea tarea) {
        try {
            tarea.correr();
        } catch (Exception ex) {
            UiErrores.operacion(this, queSeHacia, ex);
        }
    }

    // Filas inactivas con tinte rojizo y texto gris; las activas, con el fondo que diga la pantalla.
    private final class RendererDeFila extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object value, boolean sel, boolean foco, int row, int col) {
            Component componente = super.getTableCellRendererComponent(tabla, value, sel, foco, row, col);
            if (!sel) {
                int modelRow = tabla.convertRowIndexToModel(row);
                T item = modelRow < filas.size() ? filas.get(modelRow) : null;
                boolean activo = item == null || estaActivo(item);
                componente.setBackground(activo ? (item != null ? fondoDeFila(item) : Theme.ROW_BACKGROUND) : Theme.FILA_INACTIVA);
                componente.setForeground(activo ? Theme.TEXT_PRIMARY : Theme.TEXT_INACTIVE);
            }
            return componente;
        }
    }
}
