package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Usuario;
import com.kiosco.service.CuentaPagarService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.CuadroDeTotales;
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
 * - Arriba: lista de compras con su total, saldo pendiente y vencimiento. Se puede buscar por
 *   proveedor o número de factura, mostrar solo las que tienen saldo, ordenar por columna y ver
 *   el historial completo (incluidas las pagadas). Cada fila se colorea por urgencia: gris si
 *   está saldada, rojo si venció, ámbar si vence en los próximos 7 días.
 * - Abajo: pagos ya hechos a la factura elegida (fecha, forma, monto, referencia, usuario).
 * - Acciones: registrar un pago (total o parcial) y anular un pago ya registrado.
 * - Colabora con CuentaPagarService, que exige el permiso CUENTAS_PAGAR, hace cada
 *   pago o anulación en una sola transacción y, si el pago es en efectivo, asienta el egreso
 *   en la caja abierta. La pantalla no verifica permisos: muestra el aviso si el service los rechaza.
 * - Los importes son BigDecimal: decimal exacto, sin errores de redondeo.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CuentasPagarFrame: Crea la ventana; la carga de datos se difiere con invokeLater para que
 *   primero se termine de construir y mostrar la pantalla.
 * LÓGICA (lo que hace la pantalla):
 * - mostrarTotales: Rearma el saldo pendiente y el total que se ven al pie de los pagos.
 * - conectarEventos: Conecta los eventos: filtros, botones de pago y selección en las dos tablas.
 * - cargarDatos: Consulta las compras (todas, o solo las que tienen deuda si se tilda "Solo con
 *   deuda"), rearma la tabla y selecciona la primera fila para mostrar sus pagos.
 * - aplicarFiltros: Aplica los filtros de la vista y recalcula el total con lo que queda.
 * - limpiarSeleccion: Deja la tabla sin fila elegida: pagos en blanco, con el aviso, y Registrar
 *   Pago gris.
 * - getCompraSeleccionada: Devuelve la compra de la fila seleccionada (convirtiendo de vista a
 *   modelo) o null si no hay selección.
 * - cargarPagosSeleccionado: Carga en la tabla inferior los pagos de la factura seleccionada; si
 *   el pago no tiene usuario, se muestra "Sistema".
 * - pagarAlProveedor: Registra un pago a proveedor sobre la factura seleccionada.
 * - anularPagoSeleccionado: Anula el pago seleccionado de la tabla inferior; al anularlo, el saldo
 *   de la deuda aumenta nuevamente.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Crea las dos tablas (con sus modelos de solo lectura), los botones y los
 *   controles de filtro.
 * - crearTablaDeCompras: Arriba: las compras con su saldo, vencimiento y estado (id oculto,
 *   columnas tipadas para ordenar).
 * - crearTablaDePagos: Abajo: los pagos de la compra elegida.
 * - crearControles: Botones de pago, búsqueda y filtros.
 * - ubicarComponentes: Ubica los componentes: arriba los filtros y, debajo, la barra con los
 *   botones de pago; abajo, un divisor entre facturas y pagos.
 * - configurarVentana: Fija el tamaño inicial y habilita cerrar, maximizar, minimizar y
 *   redimensionar la ventana interna.
 * - configurarOrdenamiento: Configura el orden por columna, tolerando valores nulos.
 * - aplicarColoresTabla: Instala en todas las columnas de la tabla de compras un renderer que da
 *   formato a los valores (moneda, fecha).
 */
public class CuentasPagarFrame extends JInternalFrame {

    // Índices de columna del modelo de la tabla de compras. La columna 7 (Estado) solo se
    // muestra; no hace falta leerla por índice.
    private static final int COL_ID          = 0;
    private static final int COL_FECHA       = 1;
    private static final int COL_PROVEEDOR   = 2;
    private static final int COL_FACTURA     = 3;
    private static final int COL_TOTAL       = 4;
    private static final int COL_SALDO       = 5;
    private static final int COL_VENCIMIENTO = 6;
    private static final int COL_ESTADO      = 7;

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
    private DefaultTableModel pagosModel;
    /** Saldo pendiente y total de la compra elegida, al pie de sus pagos; se rearma al elegir otra. */
    private JPanel pieTotales;

    /** Se habilita al elegir una factura. */
    private JButton btnRegistrarPago;
    /** Se habilita al elegir un pago de la tabla inferior. */
    private JButton btnAnularPago;
    /** Marcado: se consultan todas las compras; sin marcar: solo las que tienen saldo pendiente. */
    private JCheckBox chkSoloDeuda;
    /** Filtro de vista: oculta las facturas con saldo cero. */
    private JButton btnLimpiar;
    private JTextField txtBuscar;
    /** Pie de la tabla de facturas: cantidad visible y la suma de sus saldos pendientes. */

    // Datos
    /** Compras cargadas, en el mismo orden que las filas del modelo (se usa para obtener la compra seleccionada). */
    private List<Compra> compras;
    /** Formato día/mes/año con que se muestran las fechas de la tabla de compras. */
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Compara importes poniendo los nulos primero (al final en orden descendente). */
    private static final Comparator<BigDecimal> NUMERO_CON_NULOS = (primero, segundo) -> {
        if (primero == null && segundo == null) return 0;
        if (primero == null) return -1;
        if (segundo == null) return 1;
        return primero.compareTo(segundo);
    };

    /** Compara fechas poniendo los nulos primero (al final en orden descendente). */
    private static final Comparator<LocalDate> FECHA_CON_NULOS = (primero, segundo) -> {
        if (primero == null && segundo == null) return 0;
        if (primero == null) return -1;
        if (segundo == null) return 1;
        return primero.compareTo(segundo);
    };

    /**
     * Crea la ventana; la carga de datos se difiere con invokeLater para que primero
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

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /** Rearma el saldo pendiente y el total que se ven al pie de los pagos. */
    private void mostrarTotales(BigDecimal saldo, BigDecimal total) {
        pieTotales.removeAll();
        pieTotales.add(CuadroDeTotales.lineas(saldo, total), BorderLayout.CENTER);
        pieTotales.revalidate();
        pieTotales.repaint();
    }

    /** Conecta los eventos: filtros, botones de pago y selección en las dos tablas. */
    private void conectarEventos() {
        // Acción: Cargar datos al cambiar el check
        chkSoloDeuda.addActionListener(e -> cargarDatos());
        // Los filtros de la vista NO reconsultan: solo re-filtran lo cargado.
        txtBuscar.addActionListener(e -> aplicarFiltros());
        // Limpiar vuelve a lo que se ve al abrir: sin texto y solo las pendientes.
        btnLimpiar.addActionListener(e -> {
            txtBuscar.setText("");
            if (chkSoloDeuda.isSelected()) {
                chkSoloDeuda.setSelected(false); // vuelve a mostrar todo, como al abrir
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

    // --- Lógica de Carga de Datos ---

    /**
     * Consulta las compras (todas, o solo las que tienen deuda si se tilda "Solo con deuda"),
     * rearma la tabla y selecciona la primera fila para mostrar sus pagos.
     * - 1) Pide la lista al service según el checkbox.
     * - 2) Copia cada compra como fila del modelo, guardando los valores tipados (fecha, importe) y
     *   no texto; el formato lo da el renderer. Sin proveedor se muestra "Sin proveedor".
     * - 3) Reaplica los filtros de vista.
     * - 4) Si hay filas, selecciona la primera; si no, vacía los pagos y deshabilita el botón de pago.
     * Solo lee de la base.
     */
    private void cargarDatos() {
        try {
            // Decidir qué lista traer del servicio según el CheckBox
            if (chkSoloDeuda.isSelected()) {
                compras = cuentaPagarService.getComprasPendientes();
            } else {
                compras = cuentaPagarService.getAllCompras();
            }

            comprasModel.setRowCount(0);

            for (Compra compra : compras) {
                BigDecimal saldo = compra.getSaldoPendienteOCero();

                comprasModel.addRow(new Object[]{
                    compra.getId(),
                    compra.getFechaCompra() != null ? compra.getFechaCompra().toLocalDate() : null,
                    compra.getNombreProveedor(),
                    compra.getNumeroFactura(),
                    compra.getTotalCompra(),
                    saldo,
                    compra.getFechaVencimiento(),   // null si la compra fue al contado
                    compra.getEstadoPago()    // un solo estado, igual que en Historial de Compras
                });
            }

            // Filtra y deja la tabla sin nada elegido, como las demás pantallas.
            aplicarFiltros();

        } catch (SQLException ex) {
            UiErrores.carga(this, "los datos de cuentas a pagar", ex);
        }
    }

    /**
     * Aplica los filtros de la vista y recalcula el total con lo que queda.
     *
     * Filtra en la VISTA, sin reconsultar: así el modelo y la lista
     * compras siguen alineados fila a fila, que es de lo que depende
     * getCompraSeleccionada. El total se suma solo sobre las filas
     * visibles, para que el rótulo coincida con lo que se ve en pantalla.
     *
     * Criterio: el texto buscado se compara, sin distinguir mayúsculas, contra el proveedor y el
     * número de factura. Al terminar
     * deja la tabla sin fila elegida (los pagos aparecen al elegir una compra).
     */
    private void aplicarFiltros() {
        String texto = txtBuscar.getText().trim().toLowerCase();
        if (texto.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                    // Busca por proveedor o por número de factura, que es como se
                    // busca una deuda: "¿cuánto le debo a X?" o "la factura 1234".
                    for (int columna : new int[]{COL_PROVEEDOR, COL_FACTURA}) {
                        Object valor = e.getModel().getValueAt(e.getIdentifier(), columna);
                        if (valor != null && valor.toString().toLowerCase().contains(texto)) return true;
                    }
                    return false;
                }
            });
        }

        limpiarSeleccion();
    }

    /** Deja la tabla sin fila elegida: pagos en blanco, con el aviso, y Registrar Pago gris. */
    private void limpiarSeleccion() {
        tblCompras.clearSelection();
        pagosModel.setRowCount(0);
        mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);
        btnRegistrarPago.setEnabled(false);
    }

    /** Devuelve la compra de la fila seleccionada (convirtiendo de vista a modelo) o null si no hay selección. */
    private Compra getCompraSeleccionada() {
        int row = tblCompras.getSelectedRow();
        if (row < 0) return null;
        
        int modelRow = tblCompras.convertRowIndexToModel(row);
        if (modelRow < 0 || modelRow >= compras.size()) return null;
        
        return compras.get(modelRow);
    }

    /** Carga en la tabla inferior los pagos de la factura seleccionada; si el pago no tiene usuario, se muestra "Sistema". */
    private void cargarPagosSeleccionado() {
        Compra compra = getCompraSeleccionada();
        if (compra == null) {
            pagosModel.setRowCount(0);
            mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);
            return;
        }
        mostrarTotales(compra.getSaldoQueSeDebe(), compra.getTotalCompra());

        try {
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            pagosModel.setRowCount(0);

            for (CompraPago pago : pagos) {
                pagosModel.addRow(new Object[]{
                    pago.getFechaPago() != null ? pago.getFechaPago().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-",
                    pago.getFormaPago() != null ? FormaPago.etiqueta(pago.getFormaPago()) : "-",
                    pago.getMonto() != null ? Formato.moneda(pago.getMonto()) : "-",
                    pago.getReferencia(),
                    pago.getUsuario().getNombreCompleto()
                });
            }
        } catch (SQLException ex) {
            UiErrores.carga(this, "el detalle de pagos", ex);
        }
    }

    // --- Manejadores de Acciones ---

    /**
     * Registra un pago a proveedor sobre la factura seleccionada.
     * - 1) Rechaza la operación si la factura ya está pagada.
     * - 2) Pide en un solo diálogo el monto (propone el saldo completo), el medio de pago y una
     *   referencia opcional (por ejemplo, el número de transferencia).
     * - 3) Regla de negocio: el monto debe ser mayor a cero y no puede superar el saldo pendiente
     *   (no se paga de más). Acepta coma o punto decimal.
     * - 4) Llama a registrarPago del service, que baja el saldo pendiente y, si el medio es
     *   efectivo, descuenta la plata de la caja abierta (si está cerrada, rechaza todo el pago).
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
        JTextField txtMonto = new JTextField(Formato.numero(saldo), 12);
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
        int respuesta = JOptionPane.showOptionDialog(this, form,
            "Registrar pago a proveedor",
            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
            null, opciones, opciones[0]);
        if (respuesta != 1) return;   // cerrar con X o Escape (-1) también cancela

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
        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar el pago al proveedor", ex);
        }
    }

    /**
     * Anula el pago seleccionado de la tabla inferior; al anularlo, el saldo de la
     * deuda aumenta nuevamente. Pide confirmación antes de ejecutar.
     *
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

        } catch (Exception ex) {
            UiErrores.operacion(this, "anular el pago", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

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
            public Class<?> getColumnClass(int columna) {
                switch (columna) {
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
        comprasModel.addColumn("Estado");      // 7  Pago parcial / Sin pagos / Pagada / Cancelada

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
        // Alto fijo (4 filas): las compras ocupan el espacio que sobra y los pagos van al pie,
        // con el saldo y el total, igual que en el historial del proveedor.
        tblPagos.setRowHeight(24);
        tblPagos.setPreferredScrollableViewportSize(new java.awt.Dimension(600, 4 * tblPagos.getRowHeight()));
    }

    /** Botones de pago, búsqueda y filtros. */
    private void crearControles() {
        btnRegistrarPago = new JButton("Registrar Pago");
        btnRegistrarPago.setEnabled(false);

        btnAnularPago = new JButton("Anular pago");
        btnAnularPago.setToolTipText("Elegí un pago de esta lista para anularlo");
        btnAnularPago.setEnabled(false);
        Theme.destructive(btnAnularPago); // no se deshace: mismo estilo que Eliminar

        chkSoloDeuda = new JCheckBox("Solo con deuda"); // al abrir se ve todo; el que quiere filtra

        // Búsqueda por proveedor o factura, para ubicar rápido una deuda en una lista larga.
        txtBuscar = new JTextField(20); // mismo ancho que en los demás listados
        txtBuscar.setToolTipText("Filtra por proveedor o número de factura");
        // El texto filtra al tipear (sin botón Buscar); Limpiar vuelve a lo que se ve al abrir.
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
        filtros.add(btnLimpiar);

        // Segundo renglón: "Solo con deuda" seguido de Registrar Pago.
        JPanel acciones = FilaDeControles.panel();
        acciones.add(chkSoloDeuda);
        acciones.add(Box.createHorizontalStrut(10));
        acciones.add(btnRegistrarPago);

        JPanel top = new JPanel(new BorderLayout());
        top.add(filtros, BorderLayout.NORTH);
        top.add(acciones, BorderLayout.CENTER);

        // Panel inferior: los pagos de la compra elegida, con el saldo y el total al pie, igual
        // que en el historial del proveedor.
        JPanel pnlDetalle = new JPanel(new BorderLayout());
        pnlDetalle.setBorder(BorderFactory.createTitledBorder("Pagos de la compra seleccionada"));

        // "Anular pago" va acá, junto a la tabla sobre la que actúa (se habilita al elegir un pago).
        JPanel cabeceraPagos = new JPanel(new BorderLayout());
        JPanel pBtnAnular = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        pBtnAnular.add(btnAnularPago);
        cabeceraPagos.add(pBtnAnular, BorderLayout.WEST);
        pnlDetalle.add(cabeceraPagos, BorderLayout.NORTH);
        pnlDetalle.add(new JScrollPane(tblPagos), BorderLayout.CENTER);

        pieTotales = new JPanel(new BorderLayout());
        pieTotales.setOpaque(false);
        mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);
        pnlDetalle.add(pieTotales, BorderLayout.SOUTH);

        // Las compras ocupan el espacio que sobra y los pagos van pegados al pie, sin división
        // arrastrable, igual que el historial del proveedor y los detalles.
        JPanel pnlFacturas = new JPanel(new BorderLayout());
        pnlFacturas.add(Theme.tablaConEstadoVacio(tblCompras,
            "No hay facturas para mostrar",
            "Probá cambiar los filtros"), BorderLayout.CENTER);

        JPanel centro = new JPanel(new BorderLayout(0, 6));
        centro.add(pnlFacturas, BorderLayout.CENTER);
        centro.add(pnlDetalle, BorderLayout.SOUTH);

        add(top, BorderLayout.NORTH);
        add(centro, BorderLayout.CENTER);
    }

    /** Fija el tamaño inicial y habilita cerrar, maximizar, minimizar y redimensionar la ventana interna. */
    private void configurarVentana() {
        setSize(1100, 700);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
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
                    List<? extends SortKey> orden = getSortKeys();
                    boolean yaDesc = !orden.isEmpty() && orden.get(0).getColumn() == column
                        && orden.get(0).getSortOrder() == SortOrder.DESCENDING;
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

    /**
     * Instala en todas las columnas de la tabla de compras un renderer que da formato a los valores
     * (moneda, fecha). Filas blancas, solo las letras en color:
     * - sin saldo: toda la fila en gris (saldada);
     * - Estado: su color (Pago parcial ámbar, Sin pagos rojo);
     * - Saldo Pend.: rojo si queda algo por pagar;
     * - Vencimiento: rojo si ya venció, ámbar si vence dentro de los próximos 7 días.
     * Una fila seleccionada conserva el color de selección.
     */
    private void aplicarColoresTabla() {
        DefaultTableCellRenderer dibujante = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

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
                    Object valor = table.getModel().getValueAt(filaModelo, COL_SALDO);
                    boolean conSaldo = (valor instanceof BigDecimal)
                        && ((BigDecimal) valor).compareTo(BigDecimal.ZERO) > 0;
                    Object valorVencimiento = table.getModel().getValueAt(filaModelo, COL_VENCIMIENTO);
                    LocalDate venc = (valorVencimiento instanceof LocalDate) ? (LocalDate) valorVencimiento : null;
                    LocalDate hoy = LocalDate.now();

                    componente.setBackground(Theme.ROW_BACKGROUND);
                    if (!conSaldo) {
                        componente.setForeground(Theme.TEXT_SECONDARY);                // saldada
                    } else if (modelo == COL_ESTADO) {
                        componente.setForeground(Theme.coloresPara(value)[1]);
                    } else if (modelo == COL_SALDO) {
                        componente.setForeground(Theme.TEXT_DANGER);
                    } else if (modelo == COL_VENCIMIENTO && venc != null && venc.isBefore(hoy)) {
                        componente.setForeground(Theme.BADGE_DANGER_TEXT);             // vencida
                    } else if (modelo == COL_VENCIMIENTO && venc != null && !venc.isAfter(hoy.plusDays(7))) {
                        componente.setForeground(Theme.BADGE_WARNING_TEXT);            // vence esta semana
                    } else {
                        componente.setForeground(Theme.TEXT_PRIMARY);
                    }
                }
                return componente;
            }
        };

        // Se asigna el mismo renderer a TODAS las columnas: Swing elige el renderer
        // por getColumnClass, así que con el modelo tipado un renderer por defecto
        // no alcanzaría y BigDecimal/LocalDate perderían el color de la fila.
        for (int i = 0; i < comprasModel.getColumnCount(); i++) {
            tblCompras.getColumnModel().getColumn(i).setCellRenderer(dibujante);
        }
    }
}