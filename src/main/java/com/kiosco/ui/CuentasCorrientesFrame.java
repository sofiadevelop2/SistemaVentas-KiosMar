package com.kiosco.ui;

import com.kiosco.constants.MedioPago;
import com.kiosco.constants.Permisos;
import com.kiosco.constants.SinPermisoException;
import com.kiosco.constants.TipoMovimientoCC;
import com.kiosco.model.CcMovimiento;
import com.kiosco.model.Cliente;
import com.kiosco.model.CuentaCorriente;
import com.kiosco.model.Usuario;
import com.kiosco.service.ClienteService;
import com.kiosco.service.CuentaCorrienteService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.BarraResumen;
import com.kiosco.ui.soporte.FilaDeControles;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumn;

/**
 * Pantalla de cuentas corrientes (CC) y fiados. El fiado es la venta a crédito: el cliente se
 * lleva la mercadería, queda debiendo y paga después. La CC es la cuenta donde el sistema anota
 * esa deuda, con un límite de crédito (tope de lo que puede deber).
 * - Arriba: lista de cuentas (cliente, DNI, límite, deuda, disponible y estado) con un buscador
 *   por nombre y tres acciones: registrar el pago de una deuda, configurar el límite y editar
 *   los datos del cliente. Las filas con deuda se pintan en rojo y las bloqueadas en gris.
 * - Abajo: historial de movimientos de la cuenta elegida (cada DEUDA y cada PAGO con saldo
 *   anterior y saldo nuevo), que se puede filtrar por tipo y por rango de fechas.
 * - Colabora con CuentaCorrienteService (saldos, pagos, límites) y
 *   ClienteService (datos del cliente). Las deudas nacen al vender a crédito, no en esta
 *   pantalla.
 * - Permisos: la pantalla no los verifica. Pagar y cambiar el límite los exige el service
 *   (CUENTAS_CORRIENTES_GESTION); si falta, se muestra el aviso de falta de permiso.
 * - Los importes son BigDecimal (decimal exacto): con double se acumularían
 *   errores de redondeo en una cuenta de dinero.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - CuentasCorrientesFrame: Crea la ventana y carga la lista de cuentas.
 * LÓGICA (lo que hace la pantalla):
 * - valorFila: Devuelve el valor de una celda, siempre resuelto contra el MODELO.
 * - cargarDatos: Carga la tabla de cuentas (la más nueva arriba) aplicando el filtro de búsqueda
 *   por nombre y limpia el historial.
 * - mostrarResumen: "Saldo · Límite · Disponible": las palabras en negrita y los montos en letra
 *   normal.
 * - buscar: Buscar: filtra los clientes por el texto.
 * - limpiar: Limpiar: sin texto, Tipo en "Todos" y la lista completa; las fechas vuelven al elegir
 *   un cliente.
 * - mostrarSinCuentaElegida: Sin cuenta elegida, el resumen queda fijo en su lugar con los tres
 *   valores en cero.
 * - alSeleccionarCuenta: Al elegir una cuenta: habilita los botones de la cuenta (Configurar,
 *   Registrar Pago de Deuda, Editar datos del cliente), carga sus movimientos y muestra el resumen
 *   de saldo, límite y disponible.
 * - filtrarMovimientos: Muestra los movimientos ya cargados aplicando los filtros de tipo y rango
 *   de fechas (ambos extremos inclusivos).
 * - ajustarRangoFechas: Pone el rango de fechas del historial desde el primer movimiento de la
 *   cuenta elegida hasta hoy, así se ve todo de entrada (sin cuenta elegida, hoy a hoy).
 * - abrirDialogoPago: Registra el cobro (total o parcial) de la deuda de la cuenta elegida.
 * - editarCliente: Abre la ficha del cliente de la cuenta elegida, con ClienteDialog, y guarda los
 *   cambios con ClienteService.save, que verifica el permiso correspondiente.
 * - volverASeleccionar: Vuelve a seleccionar al cliente recién editado.
 * - abrirConfiguracion: Cambia el límite de crédito de la cuenta elegida.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Arma la pantalla: barra de búsqueda y botones arriba, tabla de cuentas, y
 *   un panel inferior con filtros y, debajo, la línea de resumen (saldo, límite y disponible)
 *   sobre la tabla de movimientos.
 * - armarBusquedaYAcciones: Arriba, la búsqueda del cliente (filtra solo al escribir); debajo, los
 *   botones que actúan sobre la cuenta elegida.
 * - armarTablaDeCuentas: Tabla de cuentas: un renglón por cliente con su límite, deuda y
 *   disponible.
 * - armarHistorial: Abajo: filtros, resumen de la cuenta y la tabla de movimientos del cliente
 *   elegido.
 * - ocultarColumna: Deja la columna en el modelo pero fuera de la vista: el usuario no la ve, pero
 *   el código puede leer su valor (ids internos).
 */
public class CuentasCorrientesFrame extends JInternalFrame {

    /**
     * Índices de COLUMNA DEL MODELO de la tabla de cuentas.
     *
     * Se leen siempre contra el modelo, nunca contra la vista: la tabla permite
     * mover columnas con el mouse, y JTable.getValueAt interpreta el
     * índice como columna de la vista. Pasarle estos números directamente
     * leería otra columna si el usuario reordenó los encabezados.
     * Ver valorFila(int, int).
     */
    /** Oculta: id de la cuenta corriente, necesario para pagar, cambiar el límite y pedir los movimientos. */
    private static final int COL_ID          = 0;
    private static final int COL_CLIENTE     = 1;
    /** Tope de deuda permitido al cliente. */
    private static final int COL_LIMITE      = 3;
    /** Lo que el cliente debe hoy. */
    private static final int COL_DEUDA       = 4;
    /** Límite menos deuda: cuánto fiado más se le puede dar. */
    private static final int COL_DISPONIBLE  = 5;
    private static final int COL_ESTADO      = 6;
    /** Oculta, como COL_ID: identifica al cliente para abrir su ficha. */
    private static final int COL_ID_CLIENTE  = 7;
    /** Columna Tipo del historial de movimientos (la tabla de abajo). */
    private static final int COL_MOV_TIPO    = 1;

    /** Service de cuentas corrientes (CC): saldos, pagos y movimientos. */
    private final CuentaCorrienteService ccService;
    /** Service de clientes, usado para editar los datos del cliente de la cuenta. */
    private final ClienteService clienteService;
    /** Usuario logueado; queda registrado en los pagos y cambios que se hagan. */
    private final Usuario usuarioActual;

    // Cuentas (tabla de arriba)
    /** Lo que se muestra en Límite y Disponible cuando la cuenta no tiene tope de fiado (límite en cero). */
    private static final String SIN_TOPE = "Sin tope";

    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    /** true mientras "Buscar" vuelve a elegir el mismo cliente: no se pisan las fechas puestas. */
    private boolean mantenerFechas = false;
    /** Evita filtrar mientras se ajustan las fechas por código (al elegir una cuenta). */
    private boolean ajustandoFechas = false;
    private JButton btnConfig;
    private JButton btnPago;
    private JButton btnEditarCliente;

    // Movimientos (historial del cliente seleccionado)
    private JTable tblMov;
    private DefaultTableModel modelMov;
    private JComboBox<String> cmbTipo;
    /** Rango de fechas del historial: selectores de fecha, como en las demás pantallas. */
    private JSpinner spnDesde, spnHasta;
    /** Pie del historial: saldo, límite y disponible de la cuenta elegida. */
    private final BarraResumen barraResumen = new BarraResumen();
    /** Movimientos de la cuenta seleccionada; sobre esta lista se aplican los filtros sin volver a consultar. */
    private List<CcMovimiento> movimientosCargados;

    /**
     * Crea la ventana y carga la lista de cuentas.
     *
     * @param usuarioActual usuario logueado; los services lo usan para verificar permisos y dejar constancia de quién operó
     */
    public CuentasCorrientesFrame(Usuario usuarioActual) {
        super("Cuentas Corrientes & Fiados", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.ccService = new CuentaCorrienteService();
        this.clienteService = new ClienteService();

        construirPantalla();
        setSize(1100, 720);
        cargarDatos();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Devuelve el valor de una celda, siempre resuelto contra el MODELO.
     *
     * Es el único punto de acceso a los datos de una fila (cobrar, configurar el
     * límite, editar al cliente y pintar la fila). table.getValueAt
     * interpreta la columna como índice de la VISTA, así que si el usuario
     * arrastra un encabezado leería otra columna. Acá el índice de columna es
     * del modelo y solo se convierte la fila, que es lo que puede cambiar de
     * orden por el ordenamiento de la tabla. Mismo patrón que ClientesFrame.
     *
     * @param row fila EN COORDENADAS DE LA VISTA (lo que devuelve getSelectedRow)
     * @param col columna del modelo (una de las constantes COL_*)
     */
    private Object valorFila(int row, int col) {
        if (row < 0) return null;
        return tableModel.getValueAt(table.convertRowIndexToModel(row), col);
    }

    // ── Cuentas ──
    /**
     * Carga la tabla de cuentas (la más nueva arriba) aplicando el filtro de búsqueda por nombre y
     * limpia el historial.
     * Trae todas las cuentas del service y descarta en pantalla las que no contienen el texto
     * buscado (sin distinguir mayúsculas). Solo lee; no modifica la base.
     */
    private void cargarDatos() {
        try {
            List<CuentaCorriente> lista = new ArrayList<>(ccService.findAll());
            // Lo último cargado arriba, como en los demás listados (el id crece con cada cuenta nueva).
            lista.sort(Comparator.comparing(CuentaCorriente::getId,
                Comparator.nullsLast(Comparator.reverseOrder())));
            tableModel.setRowCount(0);
            String filtro = txtBuscar.getText().toLowerCase();

            for (CuentaCorriente cuenta : lista) {
                if (!filtro.isEmpty() && !cuenta.getCliente().getNombreCompleto().toLowerCase().contains(filtro)) continue;

                // Se listan TODAS las cuentas (con o sin deuda). El renderer pinta en
                // rojo a los que deben; los que están al día quedan en blanco.
                tableModel.addRow(new Object[]{
                    cuenta.getId(),
                    cuenta.getCliente().getNombreCompleto(),
                    cuenta.getCliente().getDocumento(),
                    cuenta.getLimiteCredito(),
                    cuenta.getSaldoDeuda(),
                    cuenta.getCreditoDisponible(),
                    cuenta.getEstado(),
                    cuenta.getCliente().getId()
                });
            }
        } catch (SQLException e) {
            UiErrores.carga(this, "los datos de cuentas corrientes", e);
        }

        // Al recargar se vacía el historial, porque la selección se pierde.
        movimientosCargados = null;
        modelMov.setRowCount(0);
        mostrarSinCuentaElegida();
    }

    /** "Saldo · Límite · Disponible": las palabras en negrita y los montos en letra normal. */
    private void mostrarResumen(String saldo, String limite, String disponible) {
        barraResumen.setDatos("<html><b>Saldo</b> " + saldo, "<b>Límite</b> " + limite,
            "<b>Disponible</b> " + disponible + "</html>");
    }

    /**
     * Buscar: filtra los clientes por el texto. Si el cliente que estaba elegido sigue en la
     * lista, lo vuelve a elegir sin tocar las fechas, y le aplica Tipo, Desde y Hasta.
     */
    private void buscar() {
        int filaElegida = table.getSelectedRow();
        Integer idElegido = filaElegida >= 0 ? (Integer) valorFila(filaElegida, COL_ID) : null;
        cargarDatos();
        if (idElegido == null) return;
        for (int i = 0; i < table.getRowCount(); i++) {
            if (idElegido.equals(valorFila(i, COL_ID))) {
                mantenerFechas = true; // las fechas que puso el usuario se respetan
                try {
                    table.setRowSelectionInterval(i, i);
                } finally {
                    mantenerFechas = false;
                }
                filtrarMovimientos();
                return;
            }
        }
    }

    /** Limpiar: sin texto, Tipo en "Todos" y la lista completa; las fechas vuelven al elegir un cliente. */
    private void limpiar() {
        txtBuscar.setText("");
        cmbTipo.setSelectedIndex(0);
        cargarDatos();
    }

    /** Sin cuenta elegida, el resumen queda fijo en su lugar con los tres valores en cero. */
    private void mostrarSinCuentaElegida() {
        String cero = Formato.moneda(BigDecimal.ZERO);
        mostrarResumen(cero, cero, cero);
        barraResumen.setAlerta(null);
    }

    /**
     * Al elegir una cuenta: habilita los botones de la cuenta (Configurar, Registrar Pago de
     * Deuda, Editar datos del cliente), carga sus movimientos y muestra
     * el resumen de saldo, límite y disponible. Si ya no hay fila elegida, vacía el historial.
     */
    private void alSeleccionarCuenta() {
        int row = table.getSelectedRow();
        btnEditarCliente.setEnabled(row >= 0);
        btnConfig.setEnabled(row >= 0);
        btnPago.setEnabled(row >= 0);
        if (row < 0) {
            movimientosCargados = null;
            modelMov.setRowCount(0);
            mostrarSinCuentaElegida();
            return;
        }
        Integer id = (Integer) valorFila(row, COL_ID);
        try {
            movimientosCargados = ccService.getMovimientos(id);
        } catch (Exception ex) {
            UiErrores.carga(this, "los movimientos de la cuenta", ex);
        }
        if (!mantenerFechas) ajustarRangoFechas();

        // El resumen se arma con los valores de la fila seleccionada.
        BigDecimal limite = (BigDecimal) valorFila(row, COL_LIMITE);
        BigDecimal deuda  = (BigDecimal) valorFila(row, COL_DEUDA);
        BigDecimal disp   = (BigDecimal) valorFila(row, COL_DISPONIBLE);
        boolean conTope = limite != null && limite.signum() > 0;
        mostrarResumen(Formato.moneda(deuda),
            conTope ? Formato.moneda(limite) : SIN_TOPE,
            conTope ? Formato.moneda(disp) : SIN_TOPE);
        // Etiqueta solo si ya no le queda crédito: es lo que hay que mirar antes de fiarle.
        boolean sinCredito = limite != null && limite.signum() > 0 && disp != null && disp.signum() <= 0;
        barraResumen.setAlerta(sinCredito ? "Llegó al límite de fiado" : null);

        filtrarMovimientos();
    }

    /**
     * Muestra los movimientos ya cargados aplicando los filtros de tipo y rango de fechas (ambos extremos inclusivos).
     * Trabaja sobre la lista en memoria, por lo que cambiar un filtro no vuelve a consultar la base.
     * Si "Desde" es posterior a "Hasta" se avisa y no se muestra nada.
     */
    private void filtrarMovimientos() {
        modelMov.setRowCount(0);
        if (movimientosCargados == null) return;

        String tipo = (String) cmbTipo.getSelectedItem();
        LocalDate desde = Theme.spinnerDate(spnDesde);
        LocalDate hasta = Theme.spinnerDate(spnHasta);
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            Avisos.advertencia(this, "La fecha \"Desde\" es posterior a \"Hasta\".");
            return;
        }

        for (CcMovimiento movimiento : movimientosCargados) {
            String tipoParaMostrar = TipoMovimientoCC.paraMostrar(movimiento.getTipoMovimiento(), movimiento.getDescripcion());
            if (tipo != null && !"Todos".equals(tipo) && !tipo.equals(tipoParaMostrar)) continue;

            LocalDate fecha = movimiento.getFechaMovimiento() != null ? movimiento.getFechaMovimiento().toLocalDate() : null;
            if (fecha != null) {
                if (desde != null && fecha.isBefore(desde)) continue;
                if (hasta != null && fecha.isAfter(hasta)) continue;
            }

            String ventaNro = (movimiento.getVenta() != null && movimiento.getVenta().getNumeroVenta() != null) ? movimiento.getVenta().getNumeroVenta() : "-";
            String usuario = (movimiento.getUsuario() != null && movimiento.getUsuario().getNombreCompleto() != null) ? movimiento.getUsuario().getNombreCompleto() : "-";
            String fechaStr = movimiento.getFechaMovimiento() != null
                ? movimiento.getFechaMovimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "";

            modelMov.addRow(new Object[]{
                fechaStr, tipoParaMostrar, movimiento.getMonto(),
                // Saldos con formato de plata, igual que el Monto ("$3.650,00", no "3650.00").
                movimiento.getSaldoAnterior() != null ? Formato.moneda(movimiento.getSaldoAnterior()) : "",
                movimiento.getSaldoNuevo() != null ? Formato.moneda(movimiento.getSaldoNuevo()) : "",
                // "Fiado en Venta #V-00001000" -> "Fiado": el número ya está en la columna Venta.
                movimiento.getDescripcion() != null ? movimiento.getDescripcion().replaceFirst("\\s+en Venta #\\S+", "") : "", ventaNro, usuario
            });
        }
    }

    /**
     * Pone el rango de fechas del historial desde el primer movimiento de la cuenta elegida
     * hasta hoy, así se ve todo de entrada (sin cuenta elegida, hoy a hoy).
     */
    private void ajustarRangoFechas() {
        LocalDate hoy = LocalDate.now();
        LocalDate primero = hoy;
        if (movimientosCargados != null) {
            for (CcMovimiento movimiento : movimientosCargados) {
                if (movimiento.getFechaMovimiento() != null && movimiento.getFechaMovimiento().toLocalDate().isBefore(primero))
                    primero = movimiento.getFechaMovimiento().toLocalDate();
            }
        }
        ZoneId zona = ZoneId.systemDefault();
        ajustandoFechas = true; // setear las dos fechas no debe disparar el filtro (ni el aviso de rango)
        try {
            spnDesde.setValue(Date.from(primero.atStartOfDay(zona).toInstant()));
            spnHasta.setValue(Date.from(hoy.atStartOfDay(zona).toInstant()));
        } finally {
            ajustandoFechas = false;
        }
    }

    // ── Acciones ──
    /**
     * Registra el cobro (total o parcial) de la deuda de la cuenta elegida.
     * - 1) Exige una cuenta seleccionada con deuda mayor a cero.
     * - 2) Pide el monto (propone la deuda completa), valida que sea positivo y no supere la deuda,
     *   y pide confirmación.
     * - 3) Llama a registrarPagoDeuda con forma de pago EFECTIVO: el pago se asienta
     *   siempre como efectivo. El service baja la deuda, guarda el movimiento PAGO, suma un
     *   ingreso a la caja abierta y audita, todo en una sola transacción. Si la caja está
     *   cerrada, el service rechaza el cobro y no queda nada a medias.
     * Las reglas de fondo (permiso, 2 decimales, máximo) las controla el service; esta pantalla
     * valida antes para dar un mensaje inmediato.
     */
    private void abrirDialogoPago() {
        int row = table.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una cuenta para cobrar.");
            return;
        }

        Integer id = (Integer) valorFila(row, COL_ID);
        String cliente = (String) valorFila(row, COL_CLIENTE);
        BigDecimal deuda = (BigDecimal) valorFila(row, COL_DEUDA);

        if (deuda.compareTo(BigDecimal.ZERO) <= 0) {
            Avisos.advertencia(this, "Este cliente no tiene deuda.");
            return;
        }

        String input = JOptionPane.showInputDialog(this,
            "Cliente: " + cliente
          + "\nDeuda total: " + Formato.moneda(deuda)
          + "\n\nIngrese monto a cobrar:", deuda);
        if (input != null && !input.isEmpty()) {
            try {
                BigDecimal monto = Formato.parsearImporte(input);
                if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new NumberFormatException();
                if (monto.compareTo(deuda) > 0) {
                    Avisos.advertencia(this, "El monto no puede superar la deuda.");
                    return;
                }

                // Confirmación y medio en un solo paso: un botón por cada medio con el que se
                // puede pagar una deuda (Efectivo entra a la caja; Transferencia / QR no).
                List<MedioPago> medios = MedioPago.paraCobrarDeuda();
                Object[] opciones = new Object[medios.size() + 1];
                for (int i = 0; i < medios.size(); i++) opciones[i] = medios.get(i).getEtiqueta();
                opciones[medios.size()] = "Cancelar";
                int opt = JOptionPane.showOptionDialog(this,
                    "Cobrar " + Formato.moneda(monto) + " a " + cliente + ".\n¿Cómo paga?",
                    "Confirmar cobro", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                    null, opciones, opciones[0]);
                if (opt >= 0 && opt < medios.size()) {
                    ccService.registrarPagoDeuda(id, monto, medios.get(opt).getCodigo(), usuarioActual);
                    cargarDatos();
                    Avisos.exito(this, "Pago registrado correctamente.");
                }
            } catch (NumberFormatException e) {
                Avisos.advertencia(this, "Monto inválido.");
            } catch (Exception e) {
                UiErrores.operacion(this, "registrar el pago", e);
            }
        }
    }

    /**
     * Abre la ficha del cliente de la cuenta elegida, con ClienteDialog, y guarda los cambios
     * con ClienteService.save, que verifica el permiso correspondiente.
     *
     * El Cliente se vuelve a leer por id en vez de usar el asociado a la
     * CuentaCorriente: ese proviene de un EntityManager (sesión de JPA) ya
     * cerrado, y guardarlo sería persistir una entidad desprendida. Es el mismo
     * criterio que usa ClientesFrame al editar.
     */
    private void editarCliente() {
        int row = table.getSelectedRow();
        if (row < 0) return;

        Integer idCliente = (Integer) valorFila(row, COL_ID_CLIENTE);
        if (idCliente == null) return;

        try {
            Cliente cliente = clienteService.findById(idCliente);
            if (cliente == null) {
                Avisos.advertencia(this, "No se encontró el cliente.");
                return;
            }

            ClienteDialog dlg = new ClienteDialog(
                SwingUtilities.getWindowAncestor(this), "Editar cliente", cliente);
            dlg.setVisible(true);
            if (!dlg.isConfirmed()) return;

            clienteService.save(dlg.getCliente(), usuarioActual);
            cargarDatos();
            volverASeleccionar(idCliente);
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el cliente", ex);
        }
    }

    /**
     * Vuelve a seleccionar al cliente recién editado.
     *
     * cargarDatos() limpia la tabla y con ella la selección y el historial; esta
     * reselección evita que el usuario tenga que buscar de nuevo al cliente.
     *
     * Si la fila ya no entra en el filtro de búsqueda (por ejemplo, cambió el
     * nombre), no hay nada que seleccionar y la selección queda vacía.
     */
    private void volverASeleccionar(Integer idCliente) {
        for (int i = 0; i < table.getRowCount(); i++) {
            if (idCliente.equals(valorFila(i, COL_ID_CLIENTE))) {
                table.setRowSelectionInterval(i, i);
                table.scrollRectToVisible(table.getCellRect(i, 0, true));
                return;
            }
        }
    }

    /**
     * Cambia el límite de crédito de la cuenta elegida.
     * - Regla de negocio de esta pantalla: el nuevo límite no puede ser negativo; 0 significa sin
     *   tope; uno positivo menor a la deuda actual se guarda solo si el operador lo confirma.
     * - Acepta coma o punto decimal.
     * - El guardado lo hace actualizarConfiguracion del service, que exige
     *   CUENTAS_CORRIENTES_GESTION, vuelve a validar el valor y audita el cambio.
     */
    private void abrirConfiguracion() {
        int row = table.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una cuenta para configurar su límite.");
            return;
        }

        Integer idCC = (Integer) valorFila(row, COL_ID);
        String cliente = (String) valorFila(row, COL_CLIENTE);
        BigDecimal limiteActual = (BigDecimal) valorFila(row, COL_LIMITE);
        BigDecimal deudaActual = (BigDecimal) valorFila(row, COL_DEUDA);
        if (limiteActual == null) limiteActual = BigDecimal.ZERO;
        if (deudaActual == null) deudaActual = BigDecimal.ZERO;

        JTextField txtNuevoLimite = new JTextField(Formato.numero(limiteActual));
        JPanel panel = new JPanel(new GridLayout(0, 1, 4, 4));
        panel.add(new JLabel("Cliente: " + cliente));
        panel.add(new JLabel("Límite actual: " + Formato.moneda(limiteActual)));
        panel.add(new JLabel("Deuda actual: " + Formato.moneda(deudaActual)));
        panel.add(new JLabel("Nuevo límite de crédito (0 = sin límite):"));
        panel.add(txtNuevoLimite);

        Accesibilidad.asociarEtiquetas(panel);
        int opt = JOptionPane.showConfirmDialog(this, panel, "Configurar Límite de Crédito - " + cliente,
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opt != JOptionPane.OK_OPTION) return;

        BigDecimal nuevoLimite;
        try {
            nuevoLimite = Formato.parsearImporte(txtNuevoLimite.getText());
        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, "El límite debe ser un número válido.");
            return;
        }

        if (nuevoLimite.compareTo(BigDecimal.ZERO) < 0) {
            Avisos.advertencia(this, "El límite no puede ser negativo.");
            return;
        }

        // Cero significa "sin tope". Un límite positivo menor a la deuda es válido (no obliga a pagar,
        // solo impide fiar más), pero se pide confirmación porque suele ser un error de tipeo.
        if (nuevoLimite.signum() > 0 && nuevoLimite.compareTo(deudaActual) < 0) {
            int ok = JOptionPane.showConfirmDialog(this,
                "El nuevo límite (" + Formato.moneda(nuevoLimite) + ") es menor a la deuda actual (" + Formato.moneda(deudaActual) + ").\n"
                + "El cliente no tendrá que pagar de golpe, pero no se le podrá fiar más hasta que la deuda baje.\n"
                + "¿Guardar de todos modos?",
                "Confirmar límite", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
        }

        try {
            ccService.actualizarConfiguracion(idCC, nuevoLimite, usuarioActual);
            cargarDatos();
            Avisos.exito(this, "Límite de crédito actualizado a " + Formato.moneda(nuevoLimite) + ".");
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (IllegalArgumentException ex) {
            Avisos.advertencia(this, ex.getMessage());
        } catch (SQLException ex) {
            UiErrores.operacion(this, "guardar el limite de credito", ex);
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Arma la pantalla: barra de búsqueda y botones arriba, tabla de cuentas, y un panel inferior
     * con filtros y, debajo, la línea de resumen (saldo, límite y disponible) sobre la tabla de
     * movimientos.
     * Ambas partes van en un divisor ajustable. Los clics sobre la tabla de cuentas cargan el historial.
     */
    private void construirPantalla() {
        setLayout(new BorderLayout());
        add(armarBusquedaYAcciones(), BorderLayout.NORTH);

        // Cuentas arriba y movimientos abajo, justo a la mitad cada uno y fijos (sin división
        // arrastrable). Con muchos clientes, la tabla de cuentas se recorre con la barra.
        JPanel centro = new JPanel(new java.awt.GridLayout(2, 1, 0, 6));
        centro.add(armarTablaDeCuentas());
        centro.add(armarHistorial());
        add(centro, BorderLayout.CENTER);
    }

    /**
     * Arriba, la búsqueda del cliente (filtra solo al escribir); debajo, los botones que actúan sobre
     * la cuenta elegida. Los filtros de Tipo y fechas, con Limpiar, van abajo junto a los movimientos.
     */
    private JPanel armarBusquedaYAcciones() {
        JPanel pTop = FilaDeControles.panel();
        pTop.add(new JLabel("Buscar Cliente:"));
        txtBuscar = new JTextField(20);
        pTop.add(txtBuscar);
        // Búsqueda instantánea del cliente: la lista se filtra sola al escribir, sin botón Buscar.
        javax.swing.Timer debounce = new javax.swing.Timer(200, e -> buscar());
        debounce.setRepeats(false);
        txtBuscar.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });
        txtBuscar.addActionListener(e -> buscar());

        JPanel pAcc = FilaDeControles.panel();
        pAcc.setBorder(BorderFactory.createEmptyBorder(2, 6, 6, 6)); // mismo espacio que la barra de acciones de los otros listados
        // Los tres actúan sobre la cuenta elegida: grises hasta que haya una (ver alSeleccionarCuenta).
        btnConfig = new JButton("Configurar Límite/Estado");
        btnConfig.setEnabled(false);
        btnPago = new JButton("Registrar Pago de Deuda");
        btnPago.setEnabled(false);
        btnConfig.addActionListener(e -> abrirConfiguracion());
        btnPago.addActionListener(e -> abrirDialogoPago());
        pAcc.add(btnConfig);
        pAcc.add(btnPago);
        // Solo se muestran los botones que el rol puede usar (diagnóstico R2-06): cobrar es de
        // quien mueve la caja (también el Vendedor); el límite, del Encargado.
        com.kiosco.service.UsuarioService permisos = new com.kiosco.service.UsuarioService();
        btnConfig.setVisible(permisos.tienePermiso(usuarioActual, Permisos.CUENTAS_CORRIENTES_GESTION));
        btnPago.setVisible(permisos.tienePermiso(usuarioActual, Permisos.CAJA_MOVIMIENTOS));

        // Los datos del cliente se editan con el mismo diálogo que Gestión de
        // Clientes, para corregir (por ejemplo) un teléfono sin salir de la deuda.
        // El alta, la baja y la reactivación se hacen solo en Gestión de Clientes.
        btnEditarCliente = new JButton("Editar datos del cliente");
        btnEditarCliente.setEnabled(false); // hasta que haya una cuenta elegida
        btnEditarCliente.addActionListener(e -> editarCliente());
        pAcc.add(btnEditarCliente);

        JPanel pNorth = new JPanel(new BorderLayout());
        pNorth.add(pTop, BorderLayout.NORTH);
        pNorth.add(pAcc, BorderLayout.CENTER);
        return pNorth;
    }

    /** Tabla de cuentas: un renglón por cliente con su límite, deuda y disponible. */
    private JPanel armarTablaDeCuentas() {
        // Tabla de cuentas.
        // "ID Cliente" va al final y oculta: como el nombre se guarda como texto,
        // hace falta el id para identificar al cliente y abrir su ficha.
        String[] cols = {"ID", "Cliente", "DNI", "Límite", "Deuda Actual", "Disponible", "Estado", "ID Cliente"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new EstadoDeudaRenderer());
        ocultarColumna(COL_ID);
        ocultarColumna(COL_ID_CLIENTE);
        table.getColumnModel().getColumn(COL_ESTADO).setCellRenderer(Theme.badgeRenderer());
        // Las columnas de importes se muestran con el formato de moneda del sistema
        // y no con el toString del BigDecimal ("1500.00").
        for (int col : new int[]{COL_LIMITE, COL_DEUDA, COL_DISPONIBLE}) {
            table.getColumnModel().getColumn(col).setCellRenderer(new MonedaRenderer());
        }
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) alSeleccionarCuenta();
        });

        JPanel pCuentas = new JPanel(new BorderLayout());
        pCuentas.setBorder(BorderFactory.createTitledBorder("Cuentas"));
        pCuentas.add(Theme.tablaConEstadoVacio(table,
            "No hay cuentas corrientes para mostrar",
            "Probá limpiar el filtro de búsqueda"), BorderLayout.CENTER);
        return pCuentas;
    }

    /** Abajo: filtros, resumen de la cuenta y la tabla de movimientos del cliente elegido. */
    private JPanel armarHistorial() {
        JPanel pMov = new JPanel(new BorderLayout(5, 5));
        pMov.setBorder(BorderFactory.createTitledBorder("Historial de movimientos del cliente seleccionado"));

        // Filtros de los movimientos (Tipo, Desde, Hasta), acá porque filtran esta tabla, no los clientes.
        // Tipos como se leen en el historial: un cobro no se mezcla con la reversa de una anulación (R2-02).
        cmbTipo = new JComboBox<>(new String[]{"Todos", "Deuda", "Cobro", "Anulación", "Devolución"});
        cmbTipo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                return super.getListCellRendererComponent(lista, Theme.textoDeEstado(String.valueOf(valor)), i, seleccionado, conFoco); // "DEUDA" -> "Deuda"
            }
        });
        // Al elegir una cuenta, el rango se ajusta solo: desde su primer movimiento hasta hoy.
        spnDesde = Theme.dateSpinner(LocalDate.now());
        spnHasta = Theme.dateSpinner(LocalDate.now());
        // Todos filtran al instante (sin botón). Las fechas no filtran mientras se ajustan por código.
        cmbTipo.addActionListener(e -> filtrarMovimientos());
        spnDesde.addChangeListener(e -> { if (!ajustandoFechas) filtrarMovimientos(); });
        spnHasta.addChangeListener(e -> { if (!ajustandoFechas) filtrarMovimientos(); });
        JPanel filtrosMov = FilaDeControles.panel();
        filtrosMov.add(new JLabel("Tipo:"));  filtrosMov.add(cmbTipo);
        filtrosMov.add(new JLabel("Desde:")); filtrosMov.add(spnDesde);
        filtrosMov.add(new JLabel("Hasta:")); filtrosMov.add(spnHasta);
        JButton btnLimpiar = new JButton("Limpiar"); // junto a los filtros, abajo
        btnLimpiar.addActionListener(e -> limpiar());
        filtrosMov.add(btnLimpiar);

        barraResumen.usarLetraChica();

        modelMov = new DefaultTableModel(
            new String[]{"Fecha", "Tipo", "Monto", "Saldo Ant.", "Saldo Nuevo", "Descripción", "Venta", "Usuario"}, 0) {
            @Override public boolean isCellEditable(int fila, int columna) { return false; }
        };
        tblMov = new JTable(modelMov);
        tblMov.getColumnModel().getColumn(2).setCellRenderer(new MontoRenderer());
        // "Saldo Ant." se saca de la vista: es el "Saldo Nuevo" del movimiento anterior.
        tblMov.removeColumn(tblMov.getColumnModel().getColumn(3));
        // Tipo como se lee ("Deuda", "Cobro", "Anulación", "Devolución"; ver TipoMovimientoCC.paraMostrar).
        tblMov.getColumnModel().getColumn(COL_MOV_TIPO).setCellRenderer(new DefaultTableCellRenderer() {
            @Override protected void setValue(Object valor) { setText(Theme.textoDeEstado(String.valueOf(valor))); }
        });

        mostrarSinCuentaElegida(); // fijo: en cero hasta que se elige una cuenta
        JPanel arribaMov = new JPanel(new BorderLayout());
        arribaMov.add(filtrosMov, BorderLayout.NORTH);
        arribaMov.add(barraResumen, BorderLayout.CENTER);
        pMov.add(arribaMov, BorderLayout.NORTH);
        pMov.add(new JScrollPane(tblMov), BorderLayout.CENTER);
        return pMov;
    }

    /** Deja la columna en el modelo pero fuera de la vista: el usuario no la ve, pero el código puede leer su valor (ids internos). */
    private void ocultarColumna(int col) {
        TableColumn columna = table.getColumnModel().getColumn(col);
        columna.setMinWidth(0); columna.setMaxWidth(0); columna.setPreferredWidth(0); columna.setWidth(0);
    }

    // ── Renderers ──
    /**
     * Filas blancas, solo las letras en color: toda la fila en gris si la cuenta está BLOQUEADA y
     * la Deuda en rojo si debe algo (el Estado tiene su propio color). Lee deuda y estado del
     * modelo con valorFila, no de la celda que pinta. Una fila seleccionada conserva el
     * color de selección.
     */
    class EstadoDeudaRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            if (!isSelected) {
                BigDecimal deuda = (BigDecimal) valorFila(row, COL_DEUDA);
                String estado = (String) valorFila(row, COL_ESTADO);
                componente.setBackground(Theme.ROW_BACKGROUND);
                boolean esDeuda = table.convertColumnIndexToModel(col) == COL_DEUDA;
                if ("BLOQUEADA".equals(estado)) {
                    componente.setForeground(Theme.TEXT_INACTIVE);
                } else if (esDeuda && deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0) {
                    componente.setForeground(Theme.TEXT_DANGER);
                } else {
                    componente.setForeground(Theme.TEXT_PRIMARY);
                }
            }
            return componente;
        }
    }

    /**
     * Muestra importes con el formato de moneda del sistema, conservando el color de la fila.
     *
     * Extiende EstadoDeudaRenderer y no DefaultTableCellRenderer a propósito: el
     * modelo no declara getColumnClass, así que todas las columnas son Object y
     * el renderer por defecto es el que pinta la fila. Un renderer de columna
     * tiene prioridad sobre el por defecto; si no heredara el pintado de fila,
     * Límite/Deuda/Disponible quedarían sin el color que señala la deuda.
     */
    private class MonedaRenderer extends EstadoDeudaRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.RIGHT);
            int columna = table.convertColumnIndexToModel(column);
            boolean limiteSinTope = columna == COL_LIMITE && value instanceof BigDecimal && ((BigDecimal) value).signum() <= 0;
            boolean disponibleSinTope = columna == COL_DISPONIBLE && value == null;
            if (limiteSinTope || disponibleSinTope) {
                setText(SIN_TOPE);
            } else if (value instanceof BigDecimal) {
                setText(Formato.moneda((BigDecimal) value));
            }
            return componente;
        }
    }

    /**
     * Muestra el Monto del historial como moneda alineada a la derecha y lo colorea según el tipo
     * del movimiento: rojo si es DEUDA (aumenta lo que debe), verde si es PAGO (lo reduce).
     */
    private class MontoRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component componente = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.RIGHT);
            if (value instanceof BigDecimal) {
                setText(Formato.moneda((BigDecimal) value));
            }
            if (!isSelected) {
                // Se lee contra el modelo, igual que valorFila() en la tabla de arriba.
                String tipo = String.valueOf(
                    modelMov.getValueAt(table.convertRowIndexToModel(row), COL_MOV_TIPO));
                // Rojo lo que sube la deuda, verde lo que el cliente pagó; las reversas de una
                // anulación o devolución, en el color normal: bajan la deuda pero no son un cobro.
                if ("Deuda".equals(tipo)) componente.setForeground(Theme.TEXT_DANGER);
                else if ("Cobro".equals(tipo)) componente.setForeground(Theme.TEXT_OK);
                else componente.setForeground(Theme.TEXT_PRIMARY);
            }
            return componente;
        }
    }
}
