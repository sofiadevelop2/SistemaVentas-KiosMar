package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Usuario;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.BarraResumen;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;


/**
 * Pantalla de cuentas a pagar: lo que el kiosco le debe a sus proveedores por facturas de compra
 * hechas a crédito. Es la contracara de las cuentas corrientes de clientes (esas son deudas que
 * le deben al kiosco; estas son deudas del kiosco).
 * <ul>
 *   <li>Arriba: lista de compras con su total, saldo pendiente y vencimiento. Se puede buscar por
 *       proveedor o número de factura, mostrar solo las que tienen saldo, ordenar por columna y ver
 *       el historial completo (incluidas las pagadas). Cada fila se colorea por urgencia: gris si
 *       está saldada, rojo si venció, ámbar si vence en los próximos 7 días.</li>
 *   <li>Abajo: pagos ya hechos a la factura elegida (fecha, forma, monto, referencia, usuario).</li>
 *   <li>Acciones: registrar un pago (total o parcial) y anular un pago ya registrado.</li>
 *   <li>Colabora con {@link CuentaPagarService}, que exige el permiso {@code CUENTAS_PAGAR}, hace cada
 *       pago o anulación en una sola transacción y, si el pago es en efectivo, asienta el egreso
 *       en la caja abierta. La pantalla no verifica permisos: muestra el aviso si el service los rechaza.</li>
 *   <li>Los importes son {@code BigDecimal}: decimal exacto, sin errores de redondeo.</li>
 * </ul>
 */
public class CuentasPagarFrame extends JInternalFrame {

    // Índices de columna del modelo de la tabla de compras. Las columnas 7 (Estado logístico) y
    // 8 (Estado Pago) solo se muestran; no hace falta leerlas por índice.
    private static final int COL_ID          = 0;
    private static final int COL_FECHA       = 1;
    private static final int COL_PROVEEDOR   = 2;
    private static final int COL_FACTURA     = 3;
    private static final int COL_TOTAL       = 4;
    private static final int COL_SALDO       = 5;
    private static final int COL_VENCIMIENTO = 6;

    /** Ordenador y filtro de la tabla de compras (trabaja sobre la vista, sin reconsultar la base). */
    private TableRowSorter<DefaultTableModel> sorter;

    /** Usuario logueado; el service verifica su permiso y lo registra en pagos y anulaciones. */
    private final Usuario usuarioActual;
    /** Service de cuentas a pagar: consulta deudas con proveedores y registra o anula pagos. */
    private final CuentaPagarService cuentaPagarService;

    // Componentes UI
    /** Tabla de arriba: una fila por factura de compra. */
    private JTable tblCompras;
    private DefaultTableModel comprasModel;

    /** Tabla de abajo: pagos de la factura seleccionada. */
    private JTable tblPagos;
    /** Aviso de "no hay nada elegido"; se esconde apenas hay una factura. */
    private JLabel lblSinSeleccion;    
    private DefaultTableModel pagosModel;

    /** Se habilita al elegir una factura. */
    private JButton btnRegistrarPago;
    /** Se habilita al elegir un pago de la tabla inferior. */
    private JButton btnAnularPago;
    /** Marcado: se consultan todas las compras; sin marcar: solo las que tienen saldo pendiente. */
    private JCheckBox chkVerHistorial;
    /** Filtro de vista: oculta las facturas con saldo cero. */
    private JCheckBox chkSoloConSaldo;
    private JButton btnBuscar;
    private JButton btnLimpiar;
    private JTextField txtBuscar;
    /** Pie de la tabla de facturas: cantidad visible y la suma de sus saldos pendientes. */
    private final BarraResumen barraResumen = new BarraResumen();

    // Datos
    /** Compras cargadas, en el mismo orden que las filas del modelo (se usa para obtener la compra seleccionada). */
    private List<Compra> compras;
    /** Formato día/mes/año con que se muestran las fechas de la tabla de compras. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Crea la ventana; la carga de datos se difiere con {@code invokeLater} para que primero
     * se termine de construir y mostrar la pantalla.
     *
     * @param usuarioActual usuario logueado, usado para permisos y para registrar quién paga o anula
     */
    public CuentasPagarFrame(Usuario usuarioActual) {
        super("Cuentas a Pagar - Proveedores", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.cuentaPagarService = new CuentaPagarService();
        this.compras = new ArrayList<>();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        
        // Carga inicial
        SwingUtilities.invokeLater(this::cargarDatos);
    }

    /** Crea las dos tablas (con sus modelos de solo lectura), los botones y los controles de filtro. */
    private void construirPantalla() {
        crearTablaDeCompras();
        crearTablaDePagos();
        crearControles();
    }

    /** Arriba: las compras con su saldo, vencimiento y estado (id oculto, columnas tipadas para ordenar). */
    private void crearTablaDeCompras() {
        comprasModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            /**
             * El modelo guarda VALORES tipados; el formato lo pone el renderer.
             *
             * Declarar el tipo de cada columna es lo que permite ordenar bien:
             * las fechas como texto "dd/MM/yyyy" ordenarían 01/12/2025 antes que
             * 05/03/2026, y los importes sin tipo se compararían por su texto
             * ("$9,00" quedaría después de "$10,00").
             */
            @Override
            public Class<?> getColumnClass(int c) {
                switch (c) {
                    case COL_ID:          return Integer.class;
                    case COL_FECHA:
                    case COL_VENCIMIENTO: return LocalDate.class;
                    case COL_TOTAL:
                    case COL_SALDO:       return BigDecimal.class;
                    default:              return String.class;
                }
            }
        };
        // Definición de Columnas
        comprasModel.addColumn("ID");          // 0
        comprasModel.addColumn("Fecha");       // 1
        comprasModel.addColumn("Proveedor");   // 2
        comprasModel.addColumn("Factura");     // 3
        comprasModel.addColumn("Total");       // 4
        comprasModel.addColumn("Saldo Pend."); // 5
        comprasModel.addColumn("Vencimiento"); // 6
        comprasModel.addColumn("Estado");      // 7  (logístico)
        comprasModel.addColumn("Estado Pago"); // 8  (derivado de saldo_pendiente)

        tblCompras = new JTable(comprasModel);
        tblCompras.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        // Ocultar columna ID
        tblCompras.getColumnModel().getColumn(0).setMinWidth(0);
        tblCompras.getColumnModel().getColumn(0).setMaxWidth(0);
        tblCompras.getColumnModel().getColumn(0).setWidth(0);

        // Renderer de colores y ordenamiento de la tabla de compras.
        aplicarColoresTabla();
        configurarOrdenamiento();
    }

    /** Abajo: los pagos de la compra elegida. */
    private void crearTablaDePagos() {
        pagosModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        pagosModel.addColumn("Fecha");
        pagosModel.addColumn("Forma");
        pagosModel.addColumn("Monto");
        pagosModel.addColumn("Referencia");
        pagosModel.addColumn("Usuario");

        tblPagos = new JTable(pagosModel);
        tblPagos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    }

    /** Botones de pago, búsqueda y filtros. */
    private void crearControles() {
        btnRegistrarPago = new JButton("Registrar Pago");
        btnRegistrarPago.setEnabled(false);

        btnAnularPago = new JButton("Anular Pago Seleccionado");
        btnAnularPago.setEnabled(false);
        Theme.destructive(btnAnularPago); // no se deshace: mismo estilo que Eliminar

        chkVerHistorial = new JCheckBox("Ver Historial Completo (Pagadas)");
        chkVerHistorial.setFont(Theme.FONT_HEADER);

        // Búsqueda por proveedor o factura y filtro de facturas con saldo, para
        // ubicar rápido una deuda en una lista larga.
        txtBuscar = new JTextField(20); // mismo ancho que en los demás listados
        txtBuscar.setToolTipText("Filtra por proveedor o número de factura");
        chkSoloConSaldo = new JCheckBox("Solo con saldo");
        // Buscar y Limpiar, como en los demás listados (el texto también filtra al tipear).
        btnBuscar = new JButton("Buscar");
        btnLimpiar = new JButton("Limpiar");
    }

    /**
     * Ubica los componentes: arriba los filtros y, debajo, la barra con los botones de pago;
     * abajo, un divisor entre facturas y pagos.
     */
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // Panel Superior: filtros y, debajo, las acciones (igual que los demás listados)
        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBuscar);
        filtros.add(btnBuscar);
        filtros.add(btnLimpiar);
        filtros.add(chkSoloConSaldo);
        filtros.add(chkVerHistorial);

        barraResumen.agregarAccion(btnRegistrarPago);
        barraResumen.agregarAccion(btnAnularPago);

        JPanel top = new JPanel(new BorderLayout());
        top.add(filtros, BorderLayout.NORTH);
        top.add(barraResumen, BorderLayout.CENTER);

        // Panel Inferior (Detalle de Pagos + Botón Anular)
        JPanel pnlDetalle = new JPanel(new BorderLayout());
        pnlDetalle.setBorder(BorderFactory.createTitledBorder("Historial de Pagos de la Factura Seleccionada"));
        
        // Aviso para que una tabla vacía no se interprete como un error. Se muestra
        // solo cuando no hay ninguna factura elegida: una factura elegida sin pagos
        // sí muestra la tabla vacía, porque la columna Estado Pago ya dice "Sin pagos".
        lblSinSeleccion = new JLabel("Seleccioná una factura para ver su historial de pagos.");
        lblSinSeleccion.setForeground(Theme.TEXT_SECONDARY);
        lblSinSeleccion.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        pnlDetalle.add(lblSinSeleccion, BorderLayout.NORTH);
        pnlDetalle.add(new JScrollPane(tblPagos), BorderLayout.CENTER);

        // Split Central
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        split.setResizeWeight(0.60); // 60% para compras, 40% para pagos
        // Facturas arriba.
        JPanel pnlFacturas = new JPanel(new BorderLayout());
        pnlFacturas.add(Theme.tablaConEstadoVacio(tblCompras,
            "No hay facturas para mostrar",
            "Probá cambiar los filtros o tildar \"Ver Historial Completo\""), BorderLayout.CENTER);
        split.setTopComponent(pnlFacturas);
        split.setBottomComponent(pnlDetalle);

        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
    }

    /** Conecta los eventos: filtros, botones de pago y selección en las dos tablas. */
    private void conectarEventos() {
        // Acción: Cargar datos al cambiar el check
        chkVerHistorial.addActionListener(e -> cargarDatos());
        // Los filtros de la vista NO reconsultan: solo re-filtran lo cargado.
        chkSoloConSaldo.addActionListener(e -> aplicarFiltros());
        txtBuscar.addActionListener(e -> aplicarFiltros());
        btnBuscar.addActionListener(e -> aplicarFiltros());
        // Limpiar vuelve a lo que se ve al abrir: sin texto, sin "Solo con saldo" y solo las pendientes.
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            chkSoloConSaldo.setSelected(false);
            if (chkVerHistorial.isSelected()) {
                chkVerHistorial.setSelected(false);
                cargarDatos();
            } else {
                aplicarFiltros();
            }
        });
        txtBuscar.addKeyListener(new KeyAdapter() {
            @Override public void keyReleased(KeyEvent ev) { aplicarFiltros(); }
        });

        // Acción: Registrar Pago
        btnRegistrarPago.addActionListener(e -> pagarAlProveedor());

        // Acción: Anular Pago
        btnAnularPago.addActionListener(e -> anularPagoSeleccionado());

        // Selección Tabla Compras -> Habilita botones y carga detalle
        tblCompras.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                boolean selected = tblCompras.getSelectedRow() >= 0;
                btnRegistrarPago.setEnabled(selected);
                
                if (selected) {
                    cargarPagosSeleccionado();
                } else {
                    pagosModel.setRowCount(0);
                }
            }
        });

        // Selección Tabla Pagos -> Habilita botón anular
        tblPagos.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                btnAnularPago.setEnabled(tblPagos.getSelectedRow() >= 0);
            }
        });
    }

    /** Fija el tamaño inicial y habilita cerrar, maximizar, minimizar y redimensionar la ventana interna. */
    private void configurarVentana() {
        setSize(1100, 700);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    // --- Lógica de Carga de Datos ---

    /**
     * Consulta las compras (solo pendientes, o todas si está marcado "Ver Historial
     * Completo"), rearma la tabla y selecciona la primera fila para mostrar sus pagos.
     * <ul>
     *   <li>1) Pide la lista al service según el checkbox.</li>
     *   <li>2) Copia cada compra como fila del modelo, guardando los valores tipados (fecha, importe) y
     *       no texto; el formato lo da el renderer. Sin proveedor se muestra "Sin proveedor".</li>
     *   <li>3) Reaplica los filtros de vista.</li>
     *   <li>4) Si hay filas, selecciona la primera; si no, vacía los pagos y deshabilita el botón de pago.</li>
     * </ul>
     * Solo lee de la base.
     */
    private void cargarDatos() {
        try {
            // Decidir qué lista traer del servicio según el CheckBox
            if (chkVerHistorial.isSelected()) {
                compras = cuentaPagarService.getAllCompras(); 
            } else {
                compras = cuentaPagarService.getComprasPendientes();
            }

            comprasModel.setRowCount(0);

            for (Compra c : compras) {
                BigDecimal saldo = c.getSaldoPendienteOCero();

                comprasModel.addRow(new Object[]{
                    c.getId(),
                    c.getFechaCompra() != null ? c.getFechaCompra().toLocalDate() : null,
                    c.getNombreProveedor(),
                    c.getNumeroFactura(),
                    c.getTotalCompra(),
                    saldo,
                    c.getFechaVencimiento(),   // null si la compra fue al contado
                    c.getEstadoCompra(), // PENDIENTE / RECIBIDA (logístico)
                    c.getEstadoPago()    // Sin pagos / Pago parcial / Pagada (derivado)
                });
            }

            aplicarFiltros();

            // Auto-selección: Si hay datos, seleccionar el primero para ver sus pagos
            if (comprasModel.getRowCount() > 0) {
                tblCompras.setRowSelectionInterval(0, 0);
                cargarPagosSeleccionado();
            } else {
                pagosModel.setRowCount(0);
                btnRegistrarPago.setEnabled(false);
                actualizarAvisoSinSeleccion();
            }

        } catch (SQLException ex) {
            UiErrores.carga(this, "los datos de cuentas a pagar", ex);
        }
    }

    /**
     * Aplica los filtros de la vista y recalcula el total con lo que queda.
     *
     * Filtra en la VISTA, sin reconsultar: así el modelo y la lista {@code
     * compras} siguen alineados fila a fila, que es de lo que depende
     * {@link #getCompraSeleccionada}. El total se suma solo sobre las filas
     * visibles, para que el rótulo coincida con lo que se ve en pantalla.
     * <p>
     * Criterios: "Solo con saldo" deja las filas con saldo mayor a cero; el texto buscado se
     * compara, sin distinguir mayúsculas, contra el proveedor y el número de factura. Al terminar
     * selecciona la primera fila visible (o deja sin selección si no quedó ninguna).
     */
    private void aplicarFiltros() {
        String texto = txtBuscar.getText().trim().toLowerCase();
        boolean soloConSaldo = chkSoloConSaldo.isSelected();

        if (texto.isEmpty() && !soloConSaldo) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                    if (soloConSaldo) {
                        Object v = e.getModel().getValueAt(e.getIdentifier(), COL_SALDO);
                        if (!(v instanceof BigDecimal)
                            || ((BigDecimal) v).compareTo(BigDecimal.ZERO) <= 0) return false;
                    }
                    if (texto.isEmpty()) return true;
                    // Busca por proveedor o por número de factura, que es como se
                    // busca una deuda: "¿cuánto le debo a X?" o "la factura 1234".
                    for (int c : new int[]{COL_PROVEEDOR, COL_FACTURA}) {
                        Object v = e.getModel().getValueAt(e.getIdentifier(), c);
                        if (v != null && v.toString().toLowerCase().contains(texto)) return true;
                    }
                    return false;
                }
            });
        }


        if (tblCompras.getRowCount() > 0) {
            tblCompras.setRowSelectionInterval(0, 0);
        } else {
            // Si el filtro no trae nada, la tabla de pagos queda en blanco y se
            // muestra el aviso de "sin selección".
            pagosModel.setRowCount(0);
            btnRegistrarPago.setEnabled(false);
        }
        actualizarAvisoSinSeleccion();
    }

    /** Devuelve la compra de la fila seleccionada (convirtiendo de vista a modelo) o null si no hay selección. */
    private Compra getCompraSeleccionada() {
        int row = tblCompras.getSelectedRow();
        if (row < 0) return null;
        
        int modelRow = tblCompras.convertRowIndexToModel(row);
        if (modelRow < 0 || modelRow >= compras.size()) return null;
        
        return compras.get(modelRow);
    }

    /** Muestra el aviso solo cuando no hay ninguna factura elegida. */
    private void actualizarAvisoSinSeleccion() {
        if (lblSinSeleccion != null) {
            lblSinSeleccion.setVisible(tblCompras.getSelectedRow() < 0);
        }
    }

    /** Carga en la tabla inferior los pagos de la factura seleccionada; si el pago no tiene usuario, se muestra "Sistema". */
    private void cargarPagosSeleccionado() {
        actualizarAvisoSinSeleccion();
        Compra compra = getCompraSeleccionada();
        if (compra == null) {
            pagosModel.setRowCount(0);
            return;
        }

        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            pagosModel.setRowCount(0);

            for (CompraPago p : pagos) {
                pagosModel.addRow(new Object[]{
                    p.getFechaPago() != null ? p.getFechaPago().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-",
                    p.getFormaPago() != null ? FormaPago.etiqueta(p.getFormaPago()) : "-",
                    p.getMonto() != null ? Formato.moneda(p.getMonto()) : "-",
                    p.getReferencia(),
                    p.getUsuario() != null ? p.getUsuario().getNombre() : "Sistema"
                });
            }
        } catch (SQLException ex) {
            UiErrores.carga(this, "el detalle de pagos", ex);
        }
    }

    // --- Manejadores de Acciones ---

    /**
     * Registra un pago a proveedor sobre la factura seleccionada.
     * <ul>
     *   <li>1) Rechaza la operación si la factura ya está pagada.</li>
     *   <li>2) Pide en un solo diálogo el monto (propone el saldo completo), el medio de pago y una
     *       referencia opcional (por ejemplo, el número de transferencia).</li>
     *   <li>3) Regla de negocio: el monto debe ser mayor a cero y no puede superar el saldo pendiente
     *       (no se paga de más). Acepta coma o punto decimal.</li>
     *   <li>4) Llama a {@code registrarPago} del service, que baja el saldo pendiente y, si el medio es
     *       efectivo, descuenta la plata de la caja abierta (si está cerrada, rechaza todo el pago).</li>
     * </ul>
     * Tras un pago exitoso se recargan los datos.
     */
    private void pagarAlProveedor() {
        Compra compra = getCompraSeleccionada();
        if (compra == null) return;

        BigDecimal saldo = compra.getSaldoPendienteOCero();
        
        // Validación de negocio
        if (!compra.tieneSaldoPendiente()) {
            Avisos.info(this, "Esta factura ya está pagada.");
            return;
        }

        // Un único diálogo pide monto, medio de pago y referencia.
        JTextField txtMonto = new JTextField(saldo.toPlainString(), 12);
        JComboBox<MedioPago> cmbForma = new JComboBox<>(MedioPago.paraCompras().toArray(new MedioPago[0]));
        cmbForma.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                String texto = value instanceof MedioPago ? ((MedioPago) value).getEtiqueta() : "";
                return super.getListCellRendererComponent(list, texto, index, isSelected, cellHasFocus);
            }
        });
        JTextField txtRef = new JTextField(12);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.gridwidth = 2;
        JLabel lblSaldo = new JLabel("Saldo pendiente: "
            + Formato.moneda(saldo));
        lblSaldo.setFont(lblSaldo.getFont().deriveFont(Font.BOLD));
        form.add(lblSaldo, g);
        g.gridwidth = 1;

        g.gridx = 0; g.gridy = 1; form.add(new JLabel("Monto a pagar:"), g);
        g.gridx = 1; form.add(txtMonto, g);
        g.gridx = 0; g.gridy = 2; form.add(new JLabel("Medio de pago:"), g);
        g.gridx = 1; form.add(cmbForma, g);
        g.gridx = 0; g.gridy = 3; form.add(new JLabel("Referencia (opcional):"), g);
        g.gridx = 1; form.add(txtRef, g);

        // Los botones nombran su acción y el foco inicial queda en "Cancelar",
        // igual que en los demás diálogos del sistema.
        Accesibilidad.asociarEtiquetas(form);
        Object[] opciones = { "Cancelar", "Registrar pago" };
        int r = JOptionPane.showOptionDialog(this, form,
            "Registrar pago a proveedor",
            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
            null, opciones, opciones[0]);
        if (r != 1) return;   // cerrar con X o Escape (-1) también cancela

        try {
            BigDecimal monto = Formato.parsearImporte(txtMonto.getText());

            if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("El monto debe ser mayor a 0");
            if (monto.compareTo(saldo) > 0) throw new IllegalArgumentException("El pago excede la deuda pendiente.");

            String forma = ((MedioPago) cmbForma.getSelectedItem()).getCodigo();
            String ref = txtRef.getText().trim();

            // Llamada al servicio
            cuentaPagarService.registrarPago(compra.getId(), monto, forma, ref, usuarioActual);
            
            Avisos.exito(this, "Pago registrado con éxito.");
            cargarDatos(); // Refresco automático

        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "Monto inválido.");
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar el pago al proveedor", ex);
        }
    }

    /**
     * Anula el pago seleccionado de la tabla inferior; al anularlo, el saldo de la
     * deuda aumenta nuevamente. Pide confirmación antes de ejecutar.
     * <p>
     * Si el pago había sido en efectivo, el service devuelve la plata a la caja con un ingreso
     * (por eso exige caja abierta) y elimina el registro del pago. Se vuelve a pedir la lista de
     * pagos al service para tomar el id del pago correcto a partir de la fila elegida.
     */
    private void anularPagoSeleccionado() {
        int row = tblPagos.getSelectedRow();
        if (row < 0) return;

        int opt = JOptionPane.showConfirmDialog(this, 
            "¿Está seguro de anular este pago? El saldo de la deuda aumentará.",
            "Confirmar Anulación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (opt != JOptionPane.YES_OPTION) return;

        try {
            Compra compra = getCompraSeleccionada();
            // Se vuelve a consultar la lista de pagos para que el índice 'row'
            // coincida con el pago correcto.
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            
            if (row >= pagos.size()) return; // Protección por si la lista cambió
            
            CompraPago pago = pagos.get(row); 

            // El service recibe el id del pago, no el objeto.
            cuentaPagarService.anularPago(pago.getId(), usuarioActual);
            
            Avisos.exito(this, "Pago anulado correctamente.");
            cargarDatos(); // Refresco automático de ambas tablas

        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (Exception ex) {
            UiErrores.operacion(this, "anular el pago", ex);
        }
    }

    /**
     * Configura el orden por columna, tolerando valores nulos.
     *
     * "Vencimiento" puede ser null (una compra al contado no tiene fecha de
     * vencimiento) y el orden natural de Swing fallaría con NullPointerException
     * al comparar; por eso se usan comparadores propios.
     *
     * El primer clic en Total o Saldo ordena de mayor a menor, porque en una
     * pantalla de deudas la pregunta habitual es "¿a quién le debo más?".
     */
    private void configurarOrdenamiento() {
        sorter = new TableRowSorter<DefaultTableModel>(comprasModel) {
            @Override
            public void toggleSortOrder(int column) {
                if (column == COL_TOTAL || column == COL_SALDO) {
                    List<? extends SortKey> k = getSortKeys();
                    boolean yaDesc = !k.isEmpty() && k.get(0).getColumn() == column
                        && k.get(0).getSortOrder() == SortOrder.DESCENDING;
                    setSortKeys(Collections.singletonList(new SortKey(column,
                        yaDesc ? SortOrder.ASCENDING : SortOrder.DESCENDING)));
                } else {
                    super.toggleSortOrder(column);
                }
            }
        };
        sorter.setComparator(COL_TOTAL, NUMERO_CON_NULOS);
        sorter.setComparator(COL_SALDO, NUMERO_CON_NULOS);
        sorter.setComparator(COL_FECHA, FECHA_CON_NULOS);
        sorter.setComparator(COL_VENCIMIENTO, FECHA_CON_NULOS);
        tblCompras.setRowSorter(sorter);
    }

    /** Compara importes poniendo los nulos primero (al final en orden descendente). */
    private static final Comparator<BigDecimal> NUMERO_CON_NULOS = (a, b) -> {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    };

    /** Compara fechas poniendo los nulos primero (al final en orden descendente). */
    private static final Comparator<LocalDate> FECHA_CON_NULOS = (a, b) -> {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    };

    /**
     * Instala en todas las columnas de la tabla de compras un renderer que da formato a los valores
     * (moneda, fecha) y colorea la fila por urgencia de pago:
     * <ul>
     *   <li>sin saldo: texto gris (saldada);</li>
     *   <li>vencimiento anterior a hoy: color de peligro (vencida);</li>
     *   <li>vence dentro de los próximos 7 días: color de advertencia;</li>
     *   <li>resto: colores normales (deuda sin apuro, o al contado sin vencimiento).</li>
     * </ul>
     * Una fila seleccionada conserva el color de selección.
     */
    private void aplicarColoresTabla() {
        DefaultTableCellRenderer r = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

                // Formato: los importes se muestran como moneda ("$150,00") y las
                // fechas como dd/MM/yyyy; un vencimiento vacío se muestra como "-".
                int modelo = table.convertColumnIndexToModel(column);
                if (value instanceof BigDecimal) {
                    setText(Formato.moneda((BigDecimal) value));
                    setHorizontalAlignment(SwingConstants.RIGHT);
                } else if (value instanceof LocalDate) {
                    setText(((LocalDate) value).format(DF));
                    setHorizontalAlignment(SwingConstants.LEFT);
                } else {
                    if (value == null && modelo == COL_VENCIMIENTO) setText("-");
                    setHorizontalAlignment(SwingConstants.LEFT);
                }

                if (!isSelected) {
                    // El saldo y el vencimiento se leen del MODELO por su índice, no
                    // de la posición en la vista: con la tabla ordenable y columnas
                    // movibles, la posición visual puede no coincidir.
                    int filaModelo = table.convertRowIndexToModel(row);
                    Object v = table.getModel().getValueAt(filaModelo, COL_SALDO);
                    boolean conSaldo = (v instanceof BigDecimal)
                        && ((BigDecimal) v).compareTo(BigDecimal.ZERO) > 0;
                    Object fv = table.getModel().getValueAt(filaModelo, COL_VENCIMIENTO);
                    LocalDate venc = (fv instanceof LocalDate) ? (LocalDate) fv : null;
                    LocalDate hoy = LocalDate.now();

                    if (!conSaldo) {
                        c.setBackground(Theme.ROW_BACKGROUND);
                        c.setForeground(Theme.TEXT_SECONDARY);                // saldada
                    } else if (venc != null && venc.isBefore(hoy)) {
                        c.setBackground(Theme.BADGE_DANGER_BG);     // vencida
                        c.setForeground(Theme.BADGE_DANGER_TEXT);
                    } else if (venc != null && !venc.isAfter(hoy.plusDays(7))) {
                        c.setBackground(Theme.BADGE_WARNING_BG);    // vence esta semana
                        c.setForeground(Theme.BADGE_WARNING_TEXT);
                    } else {
                        // Deuda sin apuro: no está vencida ni vence esta semana.
                        c.setBackground(Theme.CARD_WHITE);
                        c.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return c;
            }
        };

        // Se asigna el mismo renderer a TODAS las columnas: Swing elige el renderer
        // por getColumnClass, así que con el modelo tipado un renderer por defecto
        // no alcanzaría y BigDecimal/LocalDate perderían el color de la fila.
        for (int i = 0; i < comprasModel.getColumnCount(); i++) {
            tblCompras.getColumnModel().getColumn(i).setCellRenderer(r);
        }
    }
}