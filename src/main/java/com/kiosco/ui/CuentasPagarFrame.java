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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Cuentas a Pagar: lo que el kiosco les debe a los proveedores por compras a crédito.
// Ejemplo: Distribuidora Norte · factura A-0001-123 · total $36.000 · debe $26.000 · vence 10/12
// → "Registrar Pago" $10.000 en efectivo → debe $16.000 y salen $10.000 de la caja.
// (Es lo contrario del fiado: ahí los clientes le deben al kiosco; acá el kiosco debe.)
// - Arriba: las compras con su total, lo que se debe, el vencimiento y el estado. Se busca por
//   proveedor o factura. Colores: gris si está pagada, rojo si venció, ámbar si vence en 7 días.
// - Abajo: los pagos de la compra elegida.
// - Botones: registrar un pago (todo o una parte) y anular un pago.
// Todo lo revisa y guarda CuentaPagarService (permiso CUENTAS_PAGAR; el efectivo sale de la caja).
//
// Mapa del archivo:
// - CuentasPagarFrame: Arma la pantalla; los datos se cargan un instante después, así la ventana
//   aparece primero.
// LÓGICA (lo que hace la pantalla):
// - mostrarTotales: Rearma la línea de abajo de los pagos.
// - conectarEventos: Conecta todo: "Solo con deuda" vuelve a consultar; el buscador filtra lo ya
//   cargado; Limpiar vuelve a como abre; elegir una compra muestra sus pagos; elegir un pago
//   prende "Anular pago".
// - cargarDatos: Trae las compras y llena la tabla.
// - aplicarFiltros: Filtra lo que se ve por proveedor o factura (sin mayúsculas) y recalcula el
//   total con lo que queda.
// - limpiarSeleccion: Deja la tabla sin compra elegida: los pagos vacíos (con el aviso) y
//   "Registrar Pago" apagado.
// - getCompraSeleccionada: La compra de la fila elegida, o null si no hay.
// - cargarPagosSeleccionado: Pone abajo los pagos de la compra elegida (sin usuario → "Sistema").
// - pagarAlProveedor: Botón "Registrar Pago".
// - anularPagoSeleccionado: Botón "Anular pago": deshace el pago elegido; la compra vuelve a deber
//   esa plata.
// DISEÑO (cómo se ve):
// - construirPantalla: Crea las dos tablas (con sus modelos de solo lectura), los botones y los
//   controles de filtro.
// - crearTablaDeCompras: Arriba: las compras con su saldo, vencimiento y estado (id oculto,
//   columnas tipadas para ordenar).
// - crearTablaDePagos: La tabla de abajo: los pagos de la compra elegida (4 filas de alto; si hay
//   más, aparece la barra).
// - crearControles: Botones de pago, búsqueda y filtros.
// - ubicarComponentes: Acomoda la pantalla:
// - configurarVentana: Fija el tamaño inicial y habilita cerrar, maximizar, minimizar y
//   redimensionar la ventana interna.
// - configurarOrdenamiento: Orden por columna.
// - aplicarColoresTabla: Cómo se ve la tabla de compras (filas blancas, solo la letra en color):
//   1) Formato: plata "$150,00", fechas dd/MM/yyyy y "-" si no hay vencimiento.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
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

    // Ordenador y filtro de la tabla de compras (trabaja sobre la vista, sin reconsultar la base).
    private TableRowSorter<DefaultTableModel> sorter;

    // Usuario logueado; el service verifica su permiso y lo registra en pagos y anulaciones.
    private final Usuario usuarioActual;
    // Service de cuentas a pagar: consulta deudas con proveedores y registra o anula pagos.
    private final CuentaPagarService cuentaPagarService;

    // Componentes UI
    // Tabla de arriba: una fila por factura de compra.
    private JTable tblCompras;
    private DefaultTableModel comprasModel;

    // Tabla de abajo: pagos de la factura seleccionada.
    private JTable tblPagos;
    private DefaultTableModel pagosModel;
    // Saldo pendiente y total de la compra elegida, al pie de sus pagos; se rearma al elegir otra.
    private JPanel pieTotales;

    // Se habilita al elegir una factura.
    private JButton btnRegistrarPago;
    // Se habilita al elegir un pago de la tabla inferior.
    private JButton btnAnularPago;
    // Marcado: se consultan todas las compras; sin marcar: solo las que tienen saldo pendiente.
    private JCheckBox chkSoloDeuda;
    // Filtro de vista: oculta las facturas con saldo cero.
    private JButton btnLimpiar;
    private JTextField txtBuscar;
    // Pie de la tabla de facturas: cantidad visible y la suma de sus saldos pendientes.

    // Datos
    // Compras cargadas, en el mismo orden que las filas del modelo (se usa para obtener la compra seleccionada).
    private List<Compra> compras;
    // Formato día/mes/año con que se muestran las fechas de la tabla de compras.
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Compara importes poniendo los nulos primero (al final en orden descendente).
    private static final Comparator<BigDecimal> NUMERO_CON_NULOS = (primero, segundo) -> {
        if (primero == null && segundo == null) return 0;
        if (primero == null) return -1;
        if (segundo == null) return 1;
        return primero.compareTo(segundo);
    };

    // Compara fechas poniendo los nulos primero (al final en orden descendente).
    private static final Comparator<LocalDate> FECHA_CON_NULOS = (primero, segundo) -> {
        if (primero == null && segundo == null) return 0;
        if (primero == null) return -1;
        if (segundo == null) return 1;
        return primero.compareTo(segundo);
    };

    // Arma la pantalla; los datos se cargan un instante después, así la ventana aparece primero.
    public CuentasPagarFrame(Usuario usuarioActual) {
        super("Cuentas a Pagar - Proveedores", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.cuentaPagarService = new CuentaPagarService();
        this.compras = new ArrayList<>();

        construirPantalla();
        ubicarComponentes();
        conectarEventos();
        configurarVentana();
        
        SwingUtilities.invokeLater(this::cargarDatos);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Rearma la línea de abajo de los pagos. Ejemplo: "Saldo pendiente: $26.000 · Total: $36.000".
    private void mostrarTotales(BigDecimal saldo, BigDecimal total) {
        pieTotales.removeAll();
        pieTotales.add(CuadroDeTotales.lineas(saldo, total), BorderLayout.CENTER);
        pieTotales.revalidate();
        pieTotales.repaint();
    }

    // Conecta todo: "Solo con deuda" vuelve a consultar; el buscador filtra lo ya cargado; Limpiar
    // vuelve a como abre; elegir una compra muestra sus pagos; elegir un pago prende "Anular pago".
    private void conectarEventos() {
        // "Solo con deuda": vuelve a consultar.
        chkSoloDeuda.addActionListener(e -> cargarDatos());
        // El buscador no consulta: filtra lo ya cargado.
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

        btnRegistrarPago.addActionListener(e -> pagarAlProveedor());

        btnAnularPago.addActionListener(e -> anularPagoSeleccionado());

        // Elegir una compra: prende los botones y muestra sus pagos.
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

        // Elegir un pago: prende "Anular pago".
        tblPagos.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                btnAnularPago.setEnabled(tblPagos.getSelectedRow() >= 0);
            }
        });
    }

    // ─── Cargar ───

    // Trae las compras y llena la tabla.
    // 1) Con "Solo con deuda" tildado, las que se deben; si no, todas.
    // 2) Una fila por compra (fechas e importes como valores, no texto, para que se ordenen bien).
    //    Sin proveedor → "Sin proveedor".
    // 3) Aplica el buscador y deja la tabla sin compra elegida.
    private void cargarDatos() {
        try {
            // 1) ¿Todas o solo las que se deben?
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

            // 3) Buscador, y sin nada elegido (como las demás pantallas).
            aplicarFiltros();

        } catch (SQLException ex) {
            UiErrores.carga(this, "los datos de cuentas a pagar", ex);
        }
    }

    // Filtra lo que se ve por proveedor o factura (sin mayúsculas) y recalcula el total con lo que queda.
    // Ejemplo: "norte" → solo las de Distribuidora Norte, y abajo "3 facturas · $45.000".
    // Filtra la vista, sin ir a la base: así la lista de compras y las filas siguen alineadas.
    private void aplicarFiltros() {
        String texto = txtBuscar.getText().trim().toLowerCase();
        if (texto.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
                @Override
                public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                    // Proveedor o factura: así se busca una deuda ("¿cuánto le debo a X?", "la factura 1234").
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

    // Deja la tabla sin compra elegida: los pagos vacíos (con el aviso) y "Registrar Pago" apagado.
    private void limpiarSeleccion() {
        tblCompras.clearSelection();
        pagosModel.setRowCount(0);
        mostrarTotales(BigDecimal.ZERO, BigDecimal.ZERO);
        btnRegistrarPago.setEnabled(false);
    }

    // La compra de la fila elegida, o null si no hay.
    private Compra getCompraSeleccionada() {
        int row = tblCompras.getSelectedRow();
        if (row < 0) return null;
        
        int modelRow = tblCompras.convertRowIndexToModel(row);
        if (modelRow < 0 || modelRow >= compras.size()) return null;
        
        return compras.get(modelRow);
    }

    // Pone abajo los pagos de la compra elegida (sin usuario → "Sistema").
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

    // ─── Botones ───

    // Botón "Registrar Pago".
    // Ejemplo: debe $26.000 → se propone $26.000; se escribe 10.000, Efectivo → debe $16.000.
    // 1) Si ya está pagada, avisa.
    // 2) Una ventana pide el monto (propone todo lo que se debe), la forma de pago y una referencia
    //    (opcional, por ejemplo el número de transferencia).
    // 3) El monto: mayor a cero y no más de lo que se debe (acepta coma o punto).
    // 4) CuentaPagarService.registrarPago: baja la deuda y, si es efectivo, saca la plata de la caja
    //    (si está cerrada, no se guarda nada). Después recarga.
    private void pagarAlProveedor() {
        Compra compra = getCompraSeleccionada();
        if (compra == null) return;

        BigDecimal saldo = compra.getSaldoPendienteOCero();
        
        // 1) ¿Ya está pagada?
        if (!compra.tieneSaldoPendiente()) {
            Avisos.info(this, "Esta factura ya está pagada.");
            return;
        }

        // 2) Monto, forma de pago y referencia, en una sola ventana.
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
            // 3) El monto: mayor a cero y no más de lo que se debe.
            BigDecimal monto = Formato.parsearImporte(txtMonto.getText());

            if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("El monto debe ser mayor a 0");
            if (monto.compareTo(saldo) > 0) throw new IllegalArgumentException("El pago excede la deuda pendiente.");

            String forma = ((MedioPago) cmbForma.getSelectedItem()).getCodigo();
            String ref = txtRef.getText().trim();

            // 4) Registrar el pago.
            cuentaPagarService.registrarPago(compra.getId(), monto, forma, ref, usuarioActual);
            
            Avisos.exito(this, "Pago registrado con éxito.");
            cargarDatos(); // Refresco automático

        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "Monto inválido.");
        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar el pago al proveedor", ex);
        }
    }

    // Botón "Anular pago": deshace el pago elegido; la compra vuelve a deber esa plata.
    // 1) Pregunta si está seguro.
    // 2) Vuelve a leer los pagos, para tomar el que corresponde a la fila elegida.
    // 3) CuentaPagarService.anularPago: si fue en efectivo, la plata vuelve a la caja (tiene que
    //    estar abierta) y el pago se borra. Después recarga.
    private void anularPagoSeleccionado() {
        int row = tblPagos.getSelectedRow();
        if (row < 0) return;

        // 1) ¿Seguro?
        int opt = JOptionPane.showConfirmDialog(this, 
            "¿Está seguro de anular este pago? El saldo de la deuda aumentará.",
            "Confirmar Anulación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (opt != JOptionPane.YES_OPTION) return;

        try {
            Compra compra = getCompraSeleccionada();
            // 2) Leer los pagos de nuevo, para tomar el de la fila elegida.
            List<CompraPago> pagos = cuentaPagarService.getPagosDeCompra(compra.getId());
            
            if (row >= pagos.size()) return; // por si la lista cambió mientras tanto
            
            CompraPago pago = pagos.get(row); 

            // 3) Anular (se pasa el id del pago).
            cuentaPagarService.anularPago(pago.getId(), usuarioActual);
            
            Avisos.exito(this, "Pago anulado correctamente.");
            cargarDatos(); // Refresco automático de ambas tablas

        } catch (Exception ex) {
            UiErrores.operacion(this, "anular el pago", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Crea las dos tablas (con sus modelos de solo lectura), los botones y los controles de filtro.
    private void construirPantalla() {
        crearTablaDeCompras();
        crearTablaDePagos();
        crearControles();
    }

    // Arriba: las compras con su saldo, vencimiento y estado (id oculto, columnas tipadas para ordenar).
    private void crearTablaDeCompras() {
        comprasModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            // Cada columna dice su tipo real (número, fecha); el formato se pone al dibujar.
            // Así ordena bien: como texto, "01/12/2025" iría antes que "05/03/2026" y "$9,00"
            // después de "$10,00".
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
        // Las columnas.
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

        // El ID, escondido.
        tblCompras.getColumnModel().getColumn(0).setMinWidth(0);
        tblCompras.getColumnModel().getColumn(0).setMaxWidth(0);
        tblCompras.getColumnModel().getColumn(0).setWidth(0);

        // Colores y orden.
        aplicarColoresTabla();
        configurarOrdenamiento();
    }

    // La tabla de abajo: los pagos de la compra elegida (4 filas de alto; si hay más, aparece la barra).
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
        // 4 filas de alto fijo: las compras usan el resto (igual que en el historial del proveedor).
        tblPagos.setRowHeight(24);
        tblPagos.setPreferredScrollableViewportSize(new java.awt.Dimension(600, 4 * tblPagos.getRowHeight()));
    }

    // Botones de pago, búsqueda y filtros.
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
        // Filtra al escribir (sin botón Buscar); Limpiar deja todo como al abrir.
        btnLimpiar = new JButton("Limpiar");
    }

    // Acomoda la pantalla:
    // Ejemplo:
    //   Buscar: [____] [Limpiar]
    //   [ ] Solo con deuda   [Registrar Pago]
    //   (compras: Fecha, Proveedor, Factura, Total, Saldo Pend., Vencimiento, Estado)
    //   [Anular pago]
    //   (pagos de la compra elegida, 4 filas)   Saldo pendiente ... Total ...
    // 1) Arriba, la búsqueda y los botones.
    // 2) En el medio, las compras (usan todo el espacio que sobra).
    // 3) Abajo, fijo, los pagos de la compra elegida con "Anular pago" y el saldo y total al pie.
    private void ubicarComponentes() {
        setLayout(new BorderLayout());

        // 1) Búsqueda y botones.
        JPanel filtros = FilaDeControles.panel();
        filtros.add(new JLabel("Buscar:"));
        filtros.add(txtBuscar);
        filtros.add(btnLimpiar);

        // ...segundo renglón: "Solo con deuda" y Registrar Pago.
        JPanel acciones = FilaDeControles.panel();
        acciones.add(chkSoloDeuda);
        acciones.add(Box.createHorizontalStrut(10));
        acciones.add(btnRegistrarPago);

        JPanel top = new JPanel(new BorderLayout());
        top.add(filtros, BorderLayout.NORTH);
        top.add(acciones, BorderLayout.CENTER);

        // 3) Pagos de la compra elegida, con saldo y total al pie.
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

        // 2) Las compras, con el espacio que sobra; los pagos, pegados abajo.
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

    // Fija el tamaño inicial y habilita cerrar, maximizar, minimizar y redimensionar la ventana interna.
    private void configurarVentana() {
        setSize(1100, 700);
        setClosable(true);
        setMaximizable(true);
        setIconifiable(true);
        setResizable(true);
    }

    // Orden por columna.
    // 1) En Total y Saldo, el primer clic ordena de mayor a menor: la pregunta de esta pantalla es
    //    "¿a quién le debo más?".
    // 2) Una compra sin vencimiento (al contado) no da error al ordenar.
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

    // Cómo se ve la tabla de compras (filas blancas, solo la letra en color):
    // 1) Formato: plata "$150,00", fechas dd/MM/yyyy y "-" si no hay vencimiento.
    // 2) Colores: compra saldada, toda gris; Estado con su color (Pago parcial ámbar, Sin pagos rojo);
    //    Saldo Pend. en rojo si queda algo; Vencimiento rojo si venció y ámbar si vence en 7 días.
    // Ejemplo: vence el 25/11 y hoy es 23/11 → la fecha en ámbar.
    // Se pone en TODAS las columnas: si no, las de plata y fecha quedarían sin el color de la fila.
    private void aplicarColoresTabla() {
        DefaultTableCellRenderer dibujante = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);

                // 1) Formato.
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
                    // 2) Colores. Saldo y vencimiento se leen de la fila real (la tabla puede estar reordenada).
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

        // El mismo dibujo en todas las columnas.
        for (int i = 0; i < comprasModel.getColumnCount(); i++) {
            tblCompras.getColumnModel().getColumn(i).setCellRenderer(dibujante);
        }
    }
}