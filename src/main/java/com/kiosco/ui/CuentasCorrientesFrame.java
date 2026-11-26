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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Cuentas Corrientes: el fiado de cada cliente, sus cobros y su historia.
// Ejemplo: Ana Pérez · DNI 30123456 · tope $10.000 · debe $3.000 · disponible $7.000 →
// "Registrar Pago de Deuda" $1.000 en efectivo → debe $2.000 (y entran $1.000 a la caja).
// - Arriba: una fila por cliente (deuda en rojo; cuentas bloqueadas en gris), con buscador y tres
//   botones: cobrar, configurar el tope y editar los datos del cliente.
// - Abajo: la historia de la cuenta elegida (cada deuda y cada cobro, con lo que debía después),
//   con filtros de tipo y fechas.
// Las deudas nacen al vender fiado, no acá. Los permisos los revisa el service: cobrar pide
// CAJA_MOVIMIENTOS (también la vendedora); el tope pide CUENTAS_CORRIENTES_GESTION.
//
// Mapa del archivo:
// - CuentasCorrientesFrame: Arma la pantalla y carga las cuentas.
// LÓGICA (lo que hace la pantalla):
// - valorFila: El valor de una celda, leído del modelo (no de lo que se ve).
// - cargarDatos: Llena la tabla de cuentas (la más nueva arriba), con el filtro del buscador, y
//   vacía la historia.
// - mostrarResumen: La línea "Saldo · Límite · Disponible" (las palabras en negrita, los montos
//   normales).
// - buscar: Filtra los clientes por el texto.
// - limpiar: Sin texto, Tipo en "Todos" y la lista completa (las fechas se ajustan al elegir un
//   cliente).
// - mostrarSinCuentaElegida: Sin cuenta elegida: el resumen queda en su lugar, con los tres
//   valores en cero.
// - alSeleccionarCuenta: Al elegir una cuenta: prende sus botones, carga su historia y muestra el
//   resumen.
// - filtrarMovimientos: Muestra la historia ya traída, con los filtros de tipo y fechas (los dos
//   días incluidos), sin ir a la base.
// - ajustarRangoFechas: Pone las fechas desde el primer movimiento de la cuenta hasta hoy, así se
//   ve todo de entrada.
// - abrirDialogoPago: Botón "Registrar Pago de Deuda": el cliente paga todo o una parte.
// - editarCliente: Botón "Editar datos del cliente": abre ClienteDialog con el cliente de la
//   cuenta y lo guarda con ClienteService (que revisa el permiso).
// - volverASeleccionar: Vuelve a elegir al cliente recién editado (recargar la tabla pierde la
//   selección).
// - abrirConfiguracion: Botón "Configurar Límite/Estado": cambia el tope de fiado.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la pantalla de Fiado, en tres partes: 1) Arriba: buscar cliente y los
//   botones de la cuenta elegida.
// - armarBusquedaYAcciones: Arriba, la búsqueda del cliente (filtra solo al escribir); debajo, los
//   botones que actúan sobre la cuenta elegida.
// - armarTablaDeCuentas: Tabla de cuentas: un renglón por cliente con su límite, deuda y
//   disponible.
// - armarHistorial: Abajo: filtros, resumen de la cuenta y la tabla de movimientos del cliente
//   elegido.
// - ocultarColumna: Deja la columna en el modelo pero fuera de la vista: el usuario no la ve, pero
//   el código puede leer su valor (ids internos).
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
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class CuentasCorrientesFrame extends JInternalFrame {

    // Índices de COLUMNA DEL MODELO de la tabla de cuentas.
    //
    // Se leen siempre contra el modelo, nunca contra la vista: la tabla permite
    // mover columnas con el mouse, y JTable.getValueAt interpreta el
    // índice como columna de la vista. Pasarle estos números directamente
    // leería otra columna si el usuario reordenó los encabezados.
    // Ver valorFila(int, int).
    // Oculta: id de la cuenta corriente, necesario para pagar, cambiar el límite y pedir los movimientos.
    private static final int COL_ID          = 0;
    private static final int COL_CLIENTE     = 1;
    // Tope de deuda permitido al cliente.
    private static final int COL_LIMITE      = 3;
    // Lo que el cliente debe hoy.
    private static final int COL_DEUDA       = 4;
    // Límite menos deuda: cuánto fiado más se le puede dar.
    private static final int COL_DISPONIBLE  = 5;
    private static final int COL_ESTADO      = 6;
    // Oculta, como COL_ID: identifica al cliente para abrir su ficha.
    private static final int COL_ID_CLIENTE  = 7;
    // Columna Tipo del historial de movimientos (la tabla de abajo).
    private static final int COL_MOV_TIPO    = 1;

    // Service de cuentas corrientes (CC): saldos, pagos y movimientos.
    private final CuentaCorrienteService ccService;
    // Service de clientes, usado para editar los datos del cliente de la cuenta.
    private final ClienteService clienteService;
    // Usuario logueado; queda registrado en los pagos y cambios que se hagan.
    private final Usuario usuarioActual;

    // Cuentas (tabla de arriba)
    // Lo que se muestra en Límite y Disponible cuando la cuenta no tiene tope de fiado (límite en cero).
    private static final String SIN_TOPE = "Sin tope";

    private JTable table;
    private DefaultTableModel tableModel;
    private JTextField txtBuscar;
    // true mientras "Buscar" vuelve a elegir el mismo cliente: no se pisan las fechas puestas.
    private boolean mantenerFechas = false;
    // Evita filtrar mientras se ajustan las fechas por código (al elegir una cuenta).
    private boolean ajustandoFechas = false;
    private JButton btnConfig;
    private JButton btnPago;
    private JButton btnEditarCliente;

    // Movimientos (historial del cliente seleccionado)
    private JTable tblMov;
    private DefaultTableModel modelMov;
    private JComboBox<String> cmbTipo;
    // Rango de fechas del historial: selectores de fecha, como en las demás pantallas.
    private JSpinner spnDesde, spnHasta;
    // Pie del historial: saldo, límite y disponible de la cuenta elegida.
    private final BarraResumen barraResumen = new BarraResumen();
    // Movimientos de la cuenta seleccionada; sobre esta lista se aplican los filtros sin volver a consultar.
    private List<CcMovimiento> movimientosCargados;

    // Arma la pantalla y carga las cuentas.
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

    // El valor de una celda, leído del modelo (no de lo que se ve).
    // ¿Por qué? El usuario puede mover las columnas con el mouse; leyendo de la vista se tomaría otra
    // columna. Se usa para cobrar, cambiar el tope, editar al cliente y pintar las filas.
    private Object valorFila(int row, int col) {
        if (row < 0) return null;
        return tableModel.getValueAt(table.convertRowIndexToModel(row), col);
    }

    // ─── Cuentas ───
    // Llena la tabla de cuentas (la más nueva arriba), con el filtro del buscador, y vacía la historia.
    // Trae todas las cuentas (deban o no) y deja las que tienen el texto en el nombre.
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

    // La línea "Saldo · Límite · Disponible" (las palabras en negrita, los montos normales).
    private void mostrarResumen(String saldo, String limite, String disponible) {
        barraResumen.setDatos("<html><b>Saldo</b> " + saldo, "<b>Límite</b> " + limite,
            "<b>Disponible</b> " + disponible + "</html>");
    }

    // Filtra los clientes por el texto. Si el que estaba elegido sigue en la lista, lo vuelve a
    // elegir sin tocar las fechas, y le aplica los filtros de abajo.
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

    // Sin texto, Tipo en "Todos" y la lista completa (las fechas se ajustan al elegir un cliente).
    private void limpiar() {
        txtBuscar.setText("");
        cmbTipo.setSelectedIndex(0);
        cargarDatos();
    }

    // Sin cuenta elegida: el resumen queda en su lugar, con los tres valores en cero.
    private void mostrarSinCuentaElegida() {
        String cero = Formato.moneda(BigDecimal.ZERO);
        mostrarResumen(cero, cero, cero);
        barraResumen.setAlerta(null);
    }

    // Al elegir una cuenta: prende sus botones, carga su historia y muestra el resumen.
    // Si ya no le queda crédito, lo marca (es lo que hay que mirar antes de fiarle).
    // Sin fila elegida, vacía la historia.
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

    // Muestra la historia ya traída, con los filtros de tipo y fechas (los dos días incluidos), sin
    // ir a la base. "Desde" después que "Hasta" → aviso.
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
                // "Fiado en Venta #V-00001000" → "Fiado": el número ya está en la columna Venta.
                movimiento.getDescripcion() != null ? movimiento.getDescripcion().replaceFirst("\\s+en Venta #\\S+", "") : "", ventaNro, usuario
            });
        }
    }

    // Pone las fechas desde el primer movimiento de la cuenta hasta hoy, así se ve todo de entrada.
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

    // ─── Botones ───
    // Botón "Registrar Pago de Deuda": el cliente paga todo o una parte.
    // Ejemplo: debe $3.000 → se propone $3.000; se escribe 1.000 → botón "Efectivo" → debe $2.000.
    // 1) Tiene que haber una cuenta elegida que deba algo.
    // 2) Pide el monto (propone toda la deuda): mayor a cero y no más de lo que debe.
    // 3) Un botón por forma de pago (Efectivo entra a la caja; Transferencia / QR no): elegir uno
    //    es confirmar.
    // 4) CuentaCorrienteService.registrarPagoDeuda baja la deuda, deja el movimiento y Logs, todo
    //    junto. Si es efectivo y la caja está cerrada, no se guarda nada.
    private void abrirDialogoPago() {
        int row = table.getSelectedRow();
        if (row < 0) {
            Avisos.advertencia(this, "Seleccione una cuenta para cobrar.");
            return;
        }

        Integer id = (Integer) valorFila(row, COL_ID);
        String cliente = (String) valorFila(row, COL_CLIENTE);
        BigDecimal deuda = (BigDecimal) valorFila(row, COL_DEUDA);

        // 1) ¿Debe algo?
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
                // 2) El monto.
                BigDecimal monto = Formato.parsearImporte(input);
                if (monto.compareTo(BigDecimal.ZERO) <= 0) throw new NumberFormatException();
                if (monto.compareTo(deuda) > 0) {
                    Avisos.advertencia(this, "El monto no puede superar la deuda.");
                    return;
                }

                // 3) Un botón por forma de pago: elegir uno es confirmar.
                List<MedioPago> medios = MedioPago.paraCobrarDeuda();
                Object[] opciones = new Object[medios.size() + 1];
                for (int i = 0; i < medios.size(); i++) opciones[i] = medios.get(i).getEtiqueta();
                opciones[medios.size()] = "Cancelar";
                int opt = JOptionPane.showOptionDialog(this,
                    "Cobrar " + Formato.moneda(monto) + " a " + cliente + ".\n¿Cómo paga?",
                    "Confirmar cobro", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                    null, opciones, opciones[0]);
                if (opt >= 0 && opt < medios.size()) {
                    // 4) Cobrar.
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

    // Botón "Editar datos del cliente": abre ClienteDialog con el cliente de la cuenta y lo guarda con
    // ClienteService (que revisa el permiso). El cliente se vuelve a leer de la base por su id (el de
    // la cuenta viene de una conexión ya cerrada).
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

    // Vuelve a elegir al cliente recién editado (recargar la tabla pierde la selección). Si con el
    // filtro ya no aparece (por ejemplo, cambió el nombre), queda sin elegir.
    private void volverASeleccionar(Integer idCliente) {
        for (int i = 0; i < table.getRowCount(); i++) {
            if (idCliente.equals(valorFila(i, COL_ID_CLIENTE))) {
                table.setRowSelectionInterval(i, i);
                table.scrollRectToVisible(table.getCellRect(i, 0, true));
                return;
            }
        }
    }

    // Botón "Configurar Límite/Estado": cambia el tope de fiado.
    // Ejemplo: tope $10.000 → $15.000. 0 = sin tope.
    // 1) No puede ser negativo (acepta coma o punto).
    // 2) Si es menor que lo que ya debe, pregunta (no la obliga a pagar, solo no puede fiar más;
    //    suele ser un error de tipeo).
    // 3) CuentaCorrienteService lo guarda (pide CUENTAS_CORRIENTES_GESTION) y deja Logs.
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

        // 2) ¿Menor que lo que debe? Se pregunta.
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

    // Arma la pantalla de Fiado, en tres partes:
    // 1) Arriba: buscar cliente y los botones de la cuenta elegida.
    // 2) En el medio: la tabla de cuentas (un cliente por fila).
    // 3) Abajo: los movimientos de la cuenta elegida, con sus filtros y el resumen (saldo, límite y disponible).
    // Cuentas y movimientos ocupan mitad y mitad, fijos. Al elegir una cuenta se cargan sus movimientos.
    private void construirPantalla() {
        setLayout(new BorderLayout());
        // 1) Búsqueda y botones.
        add(armarBusquedaYAcciones(), BorderLayout.NORTH);

        // 2) Cuentas y 3) movimientos, mitad y mitad (con muchos clientes, se baja con la barra).
        JPanel centro = new JPanel(new java.awt.GridLayout(2, 1, 0, 6));
        centro.add(armarTablaDeCuentas());
        centro.add(armarHistorial());
        add(centro, BorderLayout.CENTER);
    }

    // Arriba, la búsqueda del cliente (filtra solo al escribir); debajo, los botones que actúan sobre
    // la cuenta elegida. Los filtros de Tipo y fechas, con Limpiar, van abajo junto a los movimientos.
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
        // Solo se muestran los botones que el rol puede usar: cobrar es de quien maneja la caja
        // (también la vendedora); el tope, del administrador.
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

    // Tabla de cuentas: un renglón por cliente con su límite, deuda y disponible.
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

    // Abajo: filtros, resumen de la cuenta y la tabla de movimientos del cliente elegido.
    private JPanel armarHistorial() {
        JPanel pMov = new JPanel(new BorderLayout(5, 5));
        pMov.setBorder(BorderFactory.createTitledBorder("Historial de movimientos del cliente seleccionado"));

        // Filtros de los movimientos (Tipo, Desde, Hasta), acá porque filtran esta tabla, no los clientes.
        // Tipos como se leen en el historial: un cobro no se mezcla con la reversa de una anulación.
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

    // Deja la columna en el modelo pero fuera de la vista: el usuario no la ve, pero el código puede leer su valor (ids internos).
    private void ocultarColumna(int col) {
        TableColumn columna = table.getColumnModel().getColumn(col);
        columna.setMinWidth(0); columna.setMaxWidth(0); columna.setPreferredWidth(0); columna.setWidth(0);
    }

    // ── Renderers ──
    // Filas blancas, solo las letras en color: toda la fila en gris si la cuenta está BLOQUEADA y
    // la Deuda en rojo si debe algo (el Estado tiene su propio color). Lee deuda y estado del
    // modelo con valorFila, no de la celda que pinta. Una fila seleccionada conserva el
    // color de selección.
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

    // Las columnas de plata (Límite, Deuda, Disponible): con formato "$1.500,00", a la derecha, y con
    // el color de la fila. Si el límite es 0 (sin tope), dice "Sin tope".
    // Hereda de EstadoDeudaRenderer para no perder el color de la fila (gris si está bloqueada, deuda
    // en rojo): si heredara del común, estas columnas quedarían sin color.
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

    // La columna Monto de los movimientos: con formato de plata, a la derecha y en color según el tipo.
    // Ejemplo: "Deuda $2.000,00" en rojo (sube lo que debe); "Cobro $1.000,00" en verde (pagó).
    // Las reversas de una anulación o devolución, en el color normal: bajan la deuda pero no son un cobro.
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
                // Deuda en rojo, Cobro en verde, el resto normal.
                if ("Deuda".equals(tipo)) componente.setForeground(Theme.TEXT_DANGER);
                else if ("Cobro".equals(tipo)) componente.setForeground(Theme.TEXT_OK);
                else componente.setForeground(Theme.TEXT_PRIMARY);
            }
            return componente;
        }
    }
}
