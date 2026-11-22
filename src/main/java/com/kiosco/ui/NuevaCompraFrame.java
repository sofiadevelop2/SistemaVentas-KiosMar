package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.model.Compra;
import com.kiosco.model.CompraDetalle;
import com.kiosco.model.CompraPago;
import com.kiosco.model.Producto;
import com.kiosco.model.Proveedor;
import com.kiosco.model.Usuario;
import com.kiosco.service.CompraService;
import com.kiosco.service.ProductoService;
import com.kiosco.service.ProveedorService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.CarritoDeProductos;
import com.kiosco.ui.soporte.ColumnaDeCobro;
import com.kiosco.ui.soporte.Formularios;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import static com.kiosco.ui.soporte.ColumnaDeCobro.agregarFila;
import static com.kiosco.ui.soporte.ColumnaDeCobro.alinearIzquierda;
import static com.kiosco.ui.soporte.ColumnaDeCobro.etiquetaDeValor;
import static com.kiosco.ui.soporte.ColumnaDeCobro.filaEtiquetaValor;
import static com.kiosco.ui.soporte.ColumnaDeCobro.separador;
import static com.kiosco.ui.soporte.ColumnaDeCobro.tarjeta;
import static com.kiosco.ui.soporte.ColumnaDeCobro.tituloDeSeccion;

/**
 * Pantalla (ventana interna del escritorio principal) para registrar una compra de mercadería a un
 * proveedor. Es la entrada de stock: al guardar, los productos comprados suman a su existencia.
 *
 * Qué ve y qué puede hacer el usuario:
 * - Arriba: proveedor (con un botón "+" para darlo de alta sin salir), número de factura y
 *   fecha de vencimiento de la deuda.
 * - Izquierda: buscador de productos con sugerencias mientras se escribe, botón "Nuevo (+)" para
 *   crear un producto en el momento y los renglones de la compra como el carrito del Punto de
 *   Venta (lo último agregado arriba, − cantidad + y X; "Limpiar carrito" quita todos).
 * - Derecha: subtotal, total y forma de pago (Efectivo, Transferencia y "A cuenta", que es lo
 *   que queda a deber al proveedor). Registrar se habilita cuando las formas cubren el total.
 *
 * Reglas que aplica la pantalla: cantidad y costo mayores a cero, cada pago con monto válido, suma
 * de pagos no mayor al total y fecha de vencimiento no anterior a hoy cuando queda deuda.
 * La fecha de vencimiento solo se habilita si hay saldo pendiente.
 *
 * Colabora con CompraService, que vuelve a validar todo, exige el permiso
 * COMPRAS_NUEVA y guarda compra, detalles, stock, pagos y egresos de caja en una única
 * transacción (si algo falla se deshace todo). ProveedorService y ProductoService
 * proveen el listado de proveedores, la búsqueda y las altas rápidas.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - NuevaCompraFrame: Crea la ventana (redimensionable, cerrable, maximizable e iconificable) y
 *   carga los proveedores.
 * LÓGICA (lo que hace la pantalla):
 * - activarMedioDePago: Activa o desactiva una forma de pago.
 * - abonado: Lo que se paga de verdad ahora: la suma de las formas activas, sin "A cuenta".
 * - sumaMetodos: Suma de los montos escritos en las formas activas; un monto vacío o inválido
 *   cuenta como cero.
 * - alCambiarMonto: Cambio en el monto de una forma.
 * - actualizarMontosAutomaticos: Vuelve a sugerir el monto de cada forma que el usuario no tocó a
 *   mano: el total menos lo cargado en las otras.
 * - restanteSugerido: Lo que falta pagar según lo ya cargado (nunca negativo); es el monto que se
 *   propone al activar otra forma.
 * - actualizarEstadoDelPago: Recalcula lo abonado y el saldo (deuda), y habilita o no Registrar
 *   con la misma regla que COBRAR en el Punto de Venta: hace falta tener productos y formas de
 *   pago que sumen exactamente el total (lo que se deba va en "A cuenta").
 * - cargarProveedores: Llena el combo con los proveedores activos (a uno desactivado no se le
 *   compra); si falla la lectura, informa el error.
 * - crearProveedor: Alta rápida de proveedor desde la compra.
 * - seleccionarProveedor: Deja seleccionado en el combo el proveedor recién creado, por id.
 * - crearProducto: Alta rápida de producto desde la compra: se crea con lo mínimo y se agrega
 *   directo a la lista de la compra.
 * - buscarProductoIncremental: Se ejecuta con cada cambio del texto de búsqueda.
 * - ocultarSugerenciasDeProducto: Oculta la lista de sugerencias, si existe.
 * - costoSugerido: Costo que se propone al agregar un producto: su último costo de compra, o null
 *   si no tiene.
 * - agregarProducto: Agrega un producto a la compra.
 * - limpiarProductos: "Limpiar carrito": quita todos los productos de la compra (para quitar uno
 *   solo está su X).
 * - redibujarRenglones: Vuelve a dibujar los renglones desde detallesList y recalcula el total.
 * - prepararNuevaCompra: Deja la pantalla lista para la próxima compra, sin cerrarla: sin
 *   productos ni formas de pago, con la factura vacía.
 * - calcularTotal: Suma los subtotales de los renglones, actualiza los rótulos de subtotal y
 *   total, y recalcula el pago.
 * - guardarCompra: Registra la compra.
 * - alCambiar: Ejecuta la acción cada vez que cambia el texto de un campo.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Construye la ventana: datos de la compra arriba y, al centro, las columnas
 *   de productos y de resumen/pago.
 * - armarPanelIzquierdo: Columna izquierda: buscador de productos y los renglones de la compra,
 *   igual que el carrito del Punto de Venta: cada uno con − cantidad + y X para quitarlo, y
 *   "Limpiar carrito" para vaciar todo.
 * - armarPanelDerecho: Columna derecha: subtotal, total, botones de forma de pago, una fila de
 *   monto por cada forma elegida y, fijos al pie, lo abonado, el saldo (deuda) y el botón
 *   Registrar.
 * - armarBotonesDePago: Un botón de selección múltiple por cada medio con el que se le paga a un
 *   proveedor (MedioPago.paraCompras()) y "A cuenta" (lo que queda a deber).
 * - construirMedioDePago: Arma la fila de una forma de pago: nombre, campo de monto (recalcula al
 *   tipear) y botón para quitarla.
 * - etiquetaForma: Texto visible de una forma: "A cuenta" o la etiqueta del medio de pago.
 * - configurarAutocompleteProducto: Prepara el buscador de productos con sugerencias.
 * - renglon: Un renglón de la compra, como en el carrito del Punto de Venta: nombre, − cantidad +,
 *   costo unitario, subtotal y X.
 * - campo (2 versiones): Igual que campo(String, JComponent), con la etiqueta asociada al control
 *   y Alt+tecla.
 */
public class NuevaCompraFrame extends JInternalFrame {

    // Servicios: capa de reglas de negocio. La pantalla solo arma los datos y delega el guardado.
    private final CompraService compraService;
    private final ProveedorService proveedorService;
    private final ProductoService productoService;
    // Usuario logueado: se pasa a los services para validar permisos y registrar la auditoría.
    private final Usuario usuarioActual;

    private JComboBox<Proveedor> cmbProveedor;
    private JButton btnNuevoProveedor;   // alta rápida, para no abandonar la compra
    private JTextField txtFactura;

    // Forma de pago MIXTA: botones multi-selección + una fila de monto por forma activa.
    // togglesPago: un botón por forma de pago, indexado por el código de la forma.
    // metodosActivos: las formas hoy seleccionadas, cada una con su fila de monto (en orden de selección).
    private final Map<String, JToggleButton> togglesPago = new LinkedHashMap<>();
    // true mientras el sistema escribe un monto sugerido, para no tomarlo como tipeado a mano.
    private boolean suprimirListenerMonto = false;
    private final Map<String, MetodoRow> metodosActivos = new LinkedHashMap<>();
    /**
     * "A cuenta": como Fiado en el Punto de Venta, pero con el proveedor. No es un pago: lo que se
     * pone acá queda como deuda en Cuentas a Pagar. Solo existe en esta pantalla, por eso no está
     * en MedioPago.
     */
    private static final String A_CUENTA = "A_CUENTA";
    private JPanel pMetodosContainer;

    // Selector de fecha de vencimiento (se habilita si queda saldo a deber)
    private JSpinner txtFechaVenc;
    private JLabel lblFechaVenc;

    // Renglones de la compra en pantalla, como el carrito del Punto de Venta: se redibujan desde
    // detallesList (lo último agregado arriba).
    private JPanel pRenglones;

    // Búsqueda de producto con autocomplete (como el carrito del POS)
    private JTextField txtBuscarProd;
    private JButton btnNuevoProducto;    // idem para productos
    private JWindow winBuscarProd;
    private DefaultListModel<Producto> modelBuscarProd;
    private JList<Producto> listBuscarProd;

    // Resumen (panel derecho)
    private JLabel lblSubtotal;
    private JLabel lblTotal;
    private JLabel lblAbonado;
    private JLabel lblSaldo;
    private JButton btnGuardar;
    // Total de la compra (suma de subtotales). Es la base para calcular lo abonado y el saldo.
    private BigDecimal totalActual = BigDecimal.ZERO;

    // Renglones de la compra (producto, cantidad, costo unitario) que se envían al service al guardar.
    private List<CompraDetalle> detallesList;

    // Colores de estado: verde = sin deuda / pago completo, rojo = hay deuda o el pago se excede.
    private static final Color VERDE_OK   = Theme.TEXT_OK;
    private static final Color ROJO_DEUDA = Theme.TEXT_DANGER;

    /**
     * Crea la ventana (redimensionable, cerrable, maximizable e iconificable) y carga los proveedores.
     *
     * @param usuarioActual usuario logueado; el service verifica que pueda registrar compras
     */
    public NuevaCompraFrame(Usuario usuarioActual) {
        super("Registrar Nueva Compra", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.compraService = new CompraService();
        this.proveedorService = new ProveedorService();
        this.productoService = new ProductoService();
        this.detallesList = new ArrayList<>();

        construirPantalla();
        setSize(1000, 720);
        cargarProveedores();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Activa o desactiva una forma de pago.
     * Al activarla se crea su fila de monto, ya sugerida con lo que falta pagar (total menos lo
     * ya cargado en las otras formas); al desactivarla se quita la fila. En ambos casos se
     * recalcula lo abonado y el saldo.
     *
     * @param forma código de la forma de pago (ver FormaPago)
     * @param on true para activarla
     */
    private void activarMedioDePago(String forma, boolean on) {
        if (on) {
            MetodoRow fila = construirMedioDePago(forma);
            metodosActivos.put(forma, fila);
            pMetodosContainer.add(fila.panel);
            suprimirListenerMonto = true;
            fila.txtMonto.setText(Formato.numero(restanteSugerido()));
            suprimirListenerMonto = false;
        } else {
            MetodoRow quitado = metodosActivos.remove(forma);
            if (quitado != null) pMetodosContainer.remove(quitado.panel);
            // Lo que cubría la forma quitada lo vuelven a cubrir las sugeridas (no tipeadas a mano).
            actualizarMontosAutomaticos();
        }
        pMetodosContainer.revalidate();
        pMetodosContainer.repaint();
        actualizarEstadoDelPago();
    }

    /** Lo que se paga de verdad ahora: la suma de las formas activas, sin "A cuenta". */
    private BigDecimal abonado() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoRow fila : metodosActivos.values()) {
            if (!A_CUENTA.equals(fila.forma)) suma = suma.add(Formato.importeOCero(fila.txtMonto.getText()));
        }
        return suma;
    }

    /** Suma de los montos escritos en las formas activas; un monto vacío o inválido cuenta como cero. */
    private BigDecimal sumaMetodos() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoRow fila : metodosActivos.values()) suma = suma.add(Formato.importeOCero(fila.txtMonto.getText()));
        return suma;
    }

    /**
     * Cambio en el monto de una forma. Si lo tipeó el usuario (y no el sistema), se marca como
     * editado a mano y las demás formas sugeridas se reajustan para cubrir el resto del total.
     */
    private void alCambiarMonto(MetodoRow fila) {
        if (!suprimirListenerMonto) {
            fila.editadoManualmente = true;
            actualizarMontosAutomaticos();
        }
        actualizarEstadoDelPago();
    }

    /**
     * Vuelve a sugerir el monto de cada forma que el usuario no tocó a mano: el total menos lo
     * cargado en las otras. Se llama al cambiar el total, al quitar una forma o al tipear otra.
     */
    private void actualizarMontosAutomaticos() {
        for (MetodoRow fila : metodosActivos.values()) {
            if (fila.editadoManualmente) continue;
            BigDecimal otros = BigDecimal.ZERO;
            for (MetodoRow otro : metodosActivos.values()) {
                if (otro != fila) otros = otros.add(Formato.importeOCero(otro.txtMonto.getText()));
            }
            BigDecimal sugerido = totalActual.subtract(otros).max(BigDecimal.ZERO).setScale(2, java.math.RoundingMode.HALF_UP);
            String texto = Formato.numero(sugerido);
            if (!texto.equals(fila.txtMonto.getText())) {
                suprimirListenerMonto = true;
                fila.txtMonto.setText(texto);
                suprimirListenerMonto = false;
            }
        }
    }

    /** Lo que falta pagar según lo ya cargado (nunca negativo); es el monto que se propone al activar otra forma. */
    private BigDecimal restanteSugerido() {
        BigDecimal restante = totalActual.subtract(sumaMetodos());
        return restante.compareTo(BigDecimal.ZERO) > 0 ? restante : BigDecimal.ZERO;
    }

    /**
     * Recalcula lo abonado y el saldo (deuda), y habilita o no Registrar con la misma regla que
     * COBRAR en el Punto de Venta: hace falta tener productos y formas de pago que sumen
     * exactamente el total (lo que se deba va en "A cuenta"). Si algo queda A cuenta, se habilita
     * la fecha de vencimiento.
     */
    private void actualizarEstadoDelPago() {
        BigDecimal abono = abonado();
        BigDecimal saldo = totalActual.subtract(abono);
        BigDecimal asignado = sumaMetodos();
        BigDecimal sinAsignar = totalActual.subtract(asignado);
        lblAbonado.setText(Formato.moneda(abono));
        lblSaldo.setText(Formato.moneda(saldo.max(BigDecimal.ZERO)));
        boolean hayDeuda = saldo.signum() > 0;
        lblSaldo.setForeground(hayDeuda ? ROJO_DEUDA : VERDE_OK);

        boolean quedaACuenta = metodosActivos.containsKey(A_CUENTA) && hayDeuda;
        txtFechaVenc.setEnabled(quedaACuenta);
        lblFechaVenc.setEnabled(quedaACuenta);

        // Igual que COBRAR: primero los productos, después formas de pago que sumen el total.
        boolean cubierto = !detallesList.isEmpty() && !metodosActivos.isEmpty() && sinAsignar.signum() == 0;

        btnGuardar.setText("Registrar compra · " + Formato.moneda(totalActual));
        btnGuardar.setEnabled(cubierto);
    }

    /** Llena el combo con los proveedores activos (a uno desactivado no se le compra); si falla la lectura, informa el error. */
    private void cargarProveedores() {
         try {
            List<Proveedor> lista = proveedorService.findActivos();
            cmbProveedor.removeAllItems();
            for (Proveedor proveedor : lista) cmbProveedor.addItem(proveedor);
        } catch (SQLException ex) {
            UiErrores.carga(this, "los proveedores", ex);
        }
    }

    /**
     * Alta rápida de proveedor desde la compra. Al volver deja seleccionado el
     * que se acaba de crear, que es el que se va a usar.
     */
    private void crearProveedor() {
        ProveedorDialog dialog = new ProveedorDialog(
            SwingUtilities.getWindowAncestor(this), "Nuevo Proveedor", null);
        dialog.setVisible(true);
        if (!dialog.isConfirmed()) return;
        try {
            Proveedor guardado = proveedorService.save(dialog.getProveedor(), usuarioActual);
            cargarProveedores();
            seleccionarProveedor(guardado);
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el proveedor", ex);
        }
    }

    /** Deja seleccionado en el combo el proveedor recién creado, por id. */
    private void seleccionarProveedor(Proveedor proveedor) {
        if (proveedor == null || proveedor.getId() == null) return;
        for (int i = 0; i < cmbProveedor.getItemCount(); i++) {
            Proveedor item = cmbProveedor.getItemAt(i);
            if (item != null && proveedor.getId().equals(item.getId())) {
                cmbProveedor.setSelectedIndex(i);
                return;
            }
        }
    }

    /**
     * Alta rápida de producto desde la compra: se crea con lo mínimo y se agrega
     * directo a la lista de la compra.
     */
    private void crearProducto() {
        Proveedor prov = (Proveedor) cmbProveedor.getSelectedItem();
        ProductoRapidoDialog dialog = ProductoRapidoDialog.paraCompra(
            SwingUtilities.getWindowAncestor(this), prov);
        dialog.setVisible(true);
        if (!dialog.isConfirmado()) return;
        try {
            Producto guardado = productoService.save(dialog.getProducto(), usuarioActual);
            agregarProducto(guardado);
            txtBuscarProd.setText("");
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    /**
     * Se ejecuta con cada cambio del texto de búsqueda. Pide al service hasta unos pocos productos
     * activos que coincidan por nombre o código de barras y posiciona la lista justo debajo del campo
     * (máximo 8 filas visibles). Si no hay texto o resultados, o falla la consulta, oculta la lista
     * sin mostrar errores para no interrumpir el tipeo.
     */
    private void buscarProductoIncremental() {
        String texto = txtBuscarProd.getText().trim();
        if (texto.isEmpty()) { ocultarSugerenciasDeProducto(); return; }
        try {
            List<Producto> res = productoService.buscarPorNombreOCodigo(texto);
            modelBuscarProd.clear();
            if (res.isEmpty() || !txtBuscarProd.isShowing()) { ocultarSugerenciasDeProducto(); return; }
            for (Producto producto : res) modelBuscarProd.addElement(producto);
            listBuscarProd.setSelectedIndex(0);
            Point loc = txtBuscarProd.getLocationOnScreen();
            winBuscarProd.setSize(Math.max(txtBuscarProd.getWidth(), 280), Math.min(res.size(), 8) * 22 + 6);
            winBuscarProd.setLocation(loc.x, loc.y + txtBuscarProd.getHeight());
            winBuscarProd.setVisible(true);
        } catch (Exception ex) { ocultarSugerenciasDeProducto(); }
    }

    /** Oculta la lista de sugerencias, si existe. */
    private void ocultarSugerenciasDeProducto() { if (winBuscarProd != null) winBuscarProd.setVisible(false); }

    /** Costo que se propone al agregar un producto: su último costo de compra, o null si no tiene. */
    private BigDecimal costoSugerido(Producto producto) {
        BigDecimal ultimo = producto.getPrecioCompra();
        return ultimo != null && ultimo.signum() > 0 ? ultimo : null;
    }

    /**
     * Agrega un producto a la compra. Si ya está, suma una unidad. Si no, pide cantidad y costo
     * unitario en un cuadro de diálogo.
     * El costo se propone con costoSugerido; si no hay, queda vacío para escribirlo. Valida que la cantidad sea un
     * entero mayor a cero y el costo mayor a $0 (se acepta coma o punto decimal). El costo se maneja
     * como BigDecimal para no perder centavos con la aritmética de coma flotante.
     * El renglón se guarda arriba de detallesList, se redibuja y se recalcula el total.
     *
     * @param producto producto a comprar
     */
    private void agregarProducto(Producto producto) {
        // Si ya está en la compra, suma una unidad (como en el Punto de Venta), sin volver a preguntar.
        for (CompraDetalle detalle : detallesList) {
            if (producto.getId() != null && producto.getId().equals(detalle.getProductoId())) {
                detalle.setCantidad(detalle.getCantidad() + 1);
                redibujarRenglones();
                return;
            }
        }
        JTextField txtCant   = new JTextField("1", 6);
        BigDecimal costoSugerido = costoSugerido(producto);
        JTextField txtPrecio = new JTextField(costoSugerido != null ? Formato.numero(costoSugerido) : "", 10);

        JPanel panel = new JPanel(new GridLayout(2, 2, 6, 6));
        panel.add(Accesibilidad.etiqueta("Cantidad:", txtCant, KeyEvent.VK_C));
        panel.add(txtCant);
        panel.add(Accesibilidad.etiqueta("Costo Unitario:", txtPrecio, KeyEvent.VK_U));
        panel.add(txtPrecio);

        int result = JOptionPane.showConfirmDialog(
            this, panel, "Agregar: " + producto.getNombre(),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);

        if (result != JOptionPane.OK_OPTION) return;

        try {
            int cant = Integer.parseInt(txtCant.getText().trim());
            BigDecimal precio = Formato.parsearImporte(txtPrecio.getText());

            if (cant <= 0) {
                Avisos.advertencia(this, "La cantidad debe ser mayor a 0.");
                return;
            }
            if (precio.compareTo(BigDecimal.ZERO) <= 0) {
                Avisos.advertencia(this, "El costo debe ser mayor a $0.");
                return;
            }

            CompraDetalle det = new CompraDetalle();
            det.setProductoId(producto.getId());
            det.setProducto(producto);
            det.setPrecioUnitario(precio);
            det.setCantidad(cant);

            detallesList.add(0, det); // lo último agregado, arriba
            redibujarRenglones();

        } catch (NumberFormatException ex) {
            Avisos.error(this, "Ingrese valores numéricos válidos.");
        }
    }

    /** "Limpiar carrito": quita todos los productos de la compra (para quitar uno solo está su X). */
    private void limpiarProductos() {
        detallesList.clear();
        redibujarRenglones();
    }

    /** Vuelve a dibujar los renglones desde detallesList y recalcula el total. */
    private void redibujarRenglones() {
        pRenglones.removeAll();
        for (CompraDetalle detalle : detallesList) pRenglones.add(renglon(detalle));
        CarritoDeProductos.mostrarDesdeArriba(pRenglones);
        calcularTotal();
    }

    /**
     * Deja la pantalla lista para la próxima compra, sin cerrarla: sin productos ni formas de
     * pago, con la factura vacía. El proveedor queda elegido (suele cargarse
     * más de una factura del mismo).
     */
    private void prepararNuevaCompra() {
        detallesList.clear();
        pRenglones.removeAll();
        pRenglones.revalidate();
        pRenglones.repaint();
        for (String forma : new ArrayList<>(metodosActivos.keySet())) {
            togglesPago.get(forma).setSelected(false);
            activarMedioDePago(forma, false);
        }
        txtFactura.setText("");
        calcularTotal();
        txtFactura.requestFocusInWindow();
    }

    /** Suma los subtotales de los renglones, actualiza los rótulos de subtotal y total, y recalcula el pago. */
    private void calcularTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle detalle : detallesList) total = total.add(detalle.getSubtotal());
        totalActual = total;
        lblSubtotal.setText(Formato.moneda(total));
        lblTotal.setText(Formato.moneda(total));
        actualizarMontosAutomaticos();
        actualizarEstadoDelPago();
    }

    /**
     * Registra la compra. Pasos:
     * - 1) Exige al menos un producto y el N° de factura.
     * - 2) Las formas tienen que sumar el total. Arma un CompraPago por cada forma
     *   activa salvo "A cuenta" (eso es el saldo); cada monto debe ser mayor a cero.
     * - 3) Verifica que lo abonado no supere el total.
     * - 4) Completa la compra (proveedor, factura, total, detalles).
     * - 5) Si queda saldo a deber, exige una fecha de vencimiento no anterior a hoy; si no hay
     *   saldo, la compra no lleva vencimiento.
     * - 6) Llama a CompraService.registrarCompra, que suma el stock y los pagos en una
     *   sola transacción; si es exitoso, informa y deja la pantalla vacía para cargar otra
     *   compra (no se cierra).
     * Errores: sin permiso se muestra el aviso correspondiente; cualquier otro fallo (regla de negocio
     * o base de datos) se informa como error de la operación y la ventana queda abierta para corregir.
     */
    private void guardarCompra(ActionEvent e) {
        if (detallesList.isEmpty()) {
            Avisos.advertencia(this, "Agregue productos.");
            return;
        }
        // El service también lo exige; acá se marca el campo para que se vea cuál falta.
        if (txtFactura.getText().trim().isEmpty()) {
            Formularios.marcarError(txtFactura, "Ingresá el número de factura.");
            Avisos.advertencia(this, "Ingresá el número de factura.");
            txtFactura.requestFocusInWindow();
            return;
        }

        try {
            // 1) Armar los pagos a partir de las formas activas (cada monto debe ser mayor a cero).
            List<CompraPago> pagos = new ArrayList<>();
            BigDecimal abono = BigDecimal.ZERO;
            if (sumaMetodos().compareTo(totalActual) != 0) {
                Avisos.advertencia(this, "Las formas de pago tienen que sumar el total ("
                    + Formato.moneda(totalActual) + "). Lo que quede a deber va en \"A cuenta\".");
                return;
            }
            for (MetodoRow fila : metodosActivos.values()) {
                if (A_CUENTA.equals(fila.forma)) continue; // no es un pago: queda como saldo de la compra
                BigDecimal monto = Formato.importeOCero(fila.txtMonto.getText());
                if (monto.compareTo(BigDecimal.ZERO) <= 0) {
                    Avisos.advertencia(this, "Ingresá un monto válido para " + etiquetaForma(fila.forma) + ".");
                    return;
                }
                CompraPago pago = new CompraPago();
                pago.setFormaPago(fila.forma);
                pago.setMonto(monto);
                pagos.add(pago);
                abono = abono.add(monto);
            }

            if (abono.compareTo(totalActual) > 0) {
                Avisos.advertencia(this, "La suma de los pagos (" + Formato.moneda(abono) + ") no puede superar el total (" + Formato.moneda(totalActual) + ").");
                return;
            }

            // 2) Completar la compra con los datos de cabecera y los renglones.
            Compra compra = new Compra();
            compra.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
            if (compra.getProveedor() != null) compra.setProveedorId(compra.getProveedor().getId());
            compra.setNumeroFactura(txtFactura.getText().trim());
            compra.setTotalCompra(totalActual);
            compra.setDetalles(detallesList);

            // 3) Si queda saldo, la compra es a crédito con el proveedor y necesita fecha de vencimiento.
            BigDecimal saldo = totalActual.subtract(abono);
            if (saldo.compareTo(BigDecimal.ZERO) > 0) {
                Date date = (Date) txtFechaVenc.getValue();
                LocalDate vencimiento = date.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
                if (vencimiento.isBefore(LocalDate.now())) {
                    Avisos.advertencia(this, "La fecha de vencimiento no puede ser anterior a hoy.");
                    return;
                }
                compra.setFechaVencimiento(vencimiento);
            } else {
                compra.setFechaVencimiento(null);
            }

            // 4) Guardado real: stock, pagos y egresos de caja en una transacción.
            compraService.registrarCompra(compra, pagos, usuarioActual);

            Avisos.exito(this, "Compra registrada exitosamente.");
            prepararNuevaCompra();

        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar la compra", ex);
        }
    }

    /** Ejecuta la acción cada vez que cambia el texto de un campo. */
    private DocumentListener alCambiar(Runnable accion) {
        return new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { accion.run(); }
            public void removeUpdate(DocumentEvent e) { accion.run(); }
            public void changedUpdate(DocumentEvent e) { accion.run(); }
        };
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /** Construye la ventana: datos de la compra arriba y, al centro, las columnas de productos y de resumen/pago. */
    private void construirPantalla() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);

        cmbProveedor = new JComboBox<>();
        txtFactura = new JTextField(15);
        // Al tipear se quita la marca de "falta la factura".
        txtFactura.getDocument().addDocumentListener(alCambiar(
            () -> Formularios.marcarError(txtFactura, null)));

        // Fecha de vencimiento de la deuda con el proveedor. Arranca deshabilitada: solo tiene sentido
        // si queda saldo a deber (ver actualizarEstadoDelPago).
        SpinnerDateModel dateModel = new SpinnerDateModel();
        txtFechaVenc = new JSpinner(dateModel);
        txtFechaVenc.setEditor(new JSpinner.DateEditor(txtFechaVenc, "dd/MM/yyyy"));
        txtFechaVenc.setEnabled(false);
        lblFechaVenc = tituloDeSeccion("VENCIMIENTO");
        lblFechaVenc.setEnabled(false);
        lblFechaVenc.setLabelFor(txtFechaVenc);
        lblFechaVenc.setDisplayedMnemonic(KeyEvent.VK_V);
        Accesibilidad.nombreExplicito(txtFechaVenc, "Fecha de vencimiento");

        // ===== NORTE: DATOS DE LA COMPRA =====
        JPanel pTop = new JPanel(new BorderLayout(0, 8));
        pTop.setOpaque(false);
        pTop.setBorder(BorderFactory.createEmptyBorder(14, 16, 6, 16));
        pTop.add(tituloDeSeccion("DATOS DE LA COMPRA"), BorderLayout.NORTH);

        JPanel pTopRow = new JPanel(new GridLayout(1, 3, 14, 0));
        pTopRow.setOpaque(false);

        // Alta rápida de proveedor, mismo patrón que el "+" de Editar Producto: permite crear un
        // proveedor nuevo sin cancelar la compra.
        btnNuevoProveedor = new JButton("+");
        btnNuevoProveedor.setMargin(new Insets(2, 6, 2, 6));
        Accesibilidad.nombreExplicito(btnNuevoProveedor, "Nuevo proveedor");
        btnNuevoProveedor.setToolTipText("Dar de alta un proveedor sin salir de la compra");
        JPanel pProv = new JPanel(new BorderLayout(5, 0));
        pProv.setOpaque(false);
        pProv.add(cmbProveedor, BorderLayout.CENTER);
        pProv.add(btnNuevoProveedor, BorderLayout.EAST);
        btnNuevoProveedor.addActionListener(e -> crearProveedor());
        pTopRow.add(campo("PROVEEDOR", pProv, cmbProveedor, KeyEvent.VK_P));
        pTopRow.add(campo("N° FACTURA", txtFactura, txtFactura, KeyEvent.VK_F));
        JPanel pVenc = new JPanel(new BorderLayout(0, 4));
        pVenc.setOpaque(false);
        pVenc.add(lblFechaVenc, BorderLayout.NORTH);
        pVenc.add(txtFechaVenc, BorderLayout.CENTER);
        pTopRow.add(pVenc);
        pTop.add(pTopRow, BorderLayout.CENTER);
        add(pTop, BorderLayout.NORTH);

        // ===== CENTRO: dos columnas =====
        JPanel pCenter = new JPanel(new BorderLayout(14, 0));
        pCenter.setOpaque(false);
        pCenter.setBorder(BorderFactory.createEmptyBorder(0, 16, 14, 16));
        pCenter.add(armarPanelIzquierdo(), BorderLayout.CENTER);
        pCenter.add(armarPanelDerecho(), BorderLayout.EAST);
        add(pCenter, BorderLayout.CENTER);

        calcularTotal();
    }

    /**
     * Columna izquierda: buscador de productos y los renglones de la compra, igual que el carrito
     * del Punto de Venta: cada uno con − cantidad + y X para quitarlo, y "Limpiar carrito" para vaciar todo.
     */
    private JComponent armarPanelIzquierdo() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);

        // Tarjeta PRODUCTOS, igual que el carrito del Punto de Venta (ver CarritoDeProductos).
        txtBuscarProd = new JTextField();
        JButton btnLimpiar = new JButton("Limpiar carrito");
        // Alta rápida de producto, mismo lugar que en el POS: permite crear un producto que todavía
        // no existe sin abandonar la compra.
        btnNuevoProducto = new JButton("Nuevo (+)");
        Accesibilidad.nombreExplicito(btnNuevoProducto, "Nuevo producto");
        Accesibilidad.nombreExplicito(txtBuscarProd, "Buscar producto por nombre o código de barras");
        Accesibilidad.nombreExplicito(btnLimpiar, "Quitar todos los productos de la compra");
        btnNuevoProducto.setToolTipText("Dar de alta un producto sin salir de la compra");
        pRenglones = new JPanel();
        JPanel prod = CarritoDeProductos.tarjeta(txtBuscarProd, btnNuevoProducto, btnLimpiar, pRenglones);
        configurarAutocompleteProducto();

        btnNuevoProducto.addActionListener(e -> crearProducto());
        btnLimpiar.addActionListener(e -> limpiarProductos());

        left.add(prod, BorderLayout.CENTER);
        return left;
    }

    /**
     * Columna derecha: subtotal, total, botones de forma de pago, una fila de monto por cada forma
     * elegida y, fijos al pie, lo abonado, el saldo (deuda) y el botón Registrar.
     */
    private JComponent armarPanelDerecho() {
        JPanel right = ColumnaDeCobro.pila();

        lblSubtotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Subtotal:"), lblSubtotal));
        right.add(Box.createVerticalStrut(8));
        agregarFila(right, separador());
        right.add(Box.createVerticalStrut(8));

        JLabel capTotal = tituloDeSeccion("TOTAL:");
        capTotal.setFont(Theme.FONT_RESUMEN);
        capTotal.setForeground(Theme.TEXT_PRIMARY);
        lblTotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 24, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(capTotal, lblTotal));
        right.add(Box.createVerticalStrut(12));

        agregarFila(right, alinearIzquierda(tituloDeSeccion("FORMA DE PAGO")));
        right.add(Box.createVerticalStrut(6));
        agregarFila(right, armarBotonesDePago());
        right.add(Box.createVerticalStrut(8));

        // Contenedor de las filas de monto por forma activa
        pMetodosContainer = new JPanel();
        pMetodosContainer.setOpaque(false);
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        agregarFila(right, pMetodosContainer);

        // Pie fijo: abonado, saldo, estado y Registrar (igual que en el Punto de Venta).
        JPanel pie = ColumnaDeCobro.pila();
        lblAbonado = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("ABONADO:"), lblAbonado));
        pie.add(Box.createVerticalStrut(6));
        lblSaldo = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 22, VERDE_OK);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("SALDO (DEUDA)"), lblSaldo));
        pie.add(Box.createVerticalStrut(12));
        // Sin botón Cancelar: la ventana ya tiene el suyo para cerrar.
        btnGuardar = ColumnaDeCobro.botonPrincipal("Registrar compra · " + Formato.moneda(BigDecimal.ZERO));
        btnGuardar.addActionListener(this::guardarCompra);
        agregarFila(pie, btnGuardar);

        JPanel columna = ColumnaDeCobro.columna(right, pie);
        columna.setPreferredSize(new Dimension(450, 10)); // mismo ancho que en el Punto de Venta
        return columna;
    }

    /**
     * Un botón de selección múltiple por cada medio con el que se le paga a un proveedor
     * (MedioPago.paraCompras()) y "A cuenta" (lo que queda a deber). Al marcar uno aparece
     * su fila de monto; al desmarcarlo, desaparece.
     */
    private JComponent armarBotonesDePago() {
        List<MedioPago> medios = MedioPago.paraCompras();
        JPanel grid = new JPanel(new GridLayout(1, medios.size() + 1, 6, 0));
        grid.setOpaque(false);
        for (MedioPago medio : medios) {
            String forma = medio.getCodigo();
            JToggleButton boton = ColumnaDeCobro.botonDeFormaDePago(medio.getEtiqueta());
            boton.addActionListener(e -> activarMedioDePago(forma, boton.isSelected()));
            togglesPago.put(forma, boton);
            grid.add(boton);
        }
        JToggleButton bCuenta = ColumnaDeCobro.botonDeFormaDePago(etiquetaForma(A_CUENTA));
        bCuenta.addActionListener(e -> activarMedioDePago(A_CUENTA, bCuenta.isSelected()));
        togglesPago.put(A_CUENTA, bCuenta);
        grid.add(bCuenta);
        // Botones chicos como en el Punto de Venta, y abajo qué significa "A cuenta".
        JLabel lblDeuda = new JLabel("<html>Lo que pongas A cuenta queda como deuda con el proveedor."
            + " La pagás después desde Cuentas a Pagar.</html>");
        lblDeuda.setFont(Theme.FONT_AYUDA);
        lblDeuda.setForeground(Theme.TEXT_SECONDARY);
        lblDeuda.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 0));
        JPanel bloque = new JPanel(new BorderLayout());
        bloque.setOpaque(false);
        bloque.add(grid, BorderLayout.NORTH);
        bloque.add(lblDeuda, BorderLayout.CENTER);
        bloque.setMaximumSize(new Dimension(Integer.MAX_VALUE, bloque.getPreferredSize().height + 20));
        return bloque;
    }

    /** Arma la fila de una forma de pago: nombre, campo de monto (recalcula al tipear) y botón para quitarla. */
    private MetodoRow construirMedioDePago(String forma) {
        MetodoRow quitado = new MetodoRow();
        quitado.forma = forma;
        quitado.txtMonto = new JTextField(8);
        quitado.txtMonto.getDocument().addDocumentListener(alCambiar(() -> alCambiarMonto(quitado)));

        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> { togglesPago.get(forma).setSelected(false); activarMedioDePago(forma, false); });
        JPanel fila = ColumnaDeCobro.filaDeFormaDePago(etiquetaForma(forma), quitado.txtMonto, btnX);
        quitado.panel = fila;
        return quitado;
    }

    /** Texto visible de una forma: "A cuenta" o la etiqueta del medio de pago. */
    private static String etiquetaForma(String forma) {
        return A_CUENTA.equals(forma) ? "A cuenta" : FormaPago.etiqueta(forma);
    }

    // --- Autocomplete de producto (estilo carrito del POS) ---
    /**
     * Prepara el buscador de productos con sugerencias.
     * Al tipear se consulta el service y se muestra una lista flotante (ventana sin foco, para que
     * el cursor siga en el campo de texto) con nombre, costo y stock; al hacer clic en una
     * sugerencia se agrega el producto. Escape o perder el foco cierran la lista.
     * En la lista se muestra el último costo de compra y, si el producto no lo tiene, el precio de venta.
     */
    private void configurarAutocompleteProducto() {
        modelBuscarProd = new DefaultListModel<>();
        listBuscarProd = new JList<>(modelBuscarProd);
        listBuscarProd.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> lista, Object valor, int i, boolean seleccionado, boolean conFoco) {
                Component componente = super.getListCellRendererComponent(lista, valor, i, seleccionado, conFoco);
                if (valor instanceof Producto) {
                    Producto producto = (Producto) valor;
                    BigDecimal costo = producto.getPrecioCompra() != null ? producto.getPrecioCompra() : producto.getPrecioVenta();
                    setText(producto.getNombre() + "   —   " + Formato.moneda(costo) + "   (stock " + producto.getStockActual() + ")");
                }
                return componente;
            }
        });
        listBuscarProd.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                int idx = listBuscarProd.locationToIndex(e.getPoint());
                if (idx >= 0) {
                    Producto producto = modelBuscarProd.get(idx);
                    ocultarSugerenciasDeProducto();
                    txtBuscarProd.setText("");
                    agregarProducto(producto);
                }
            }
        });
        winBuscarProd = new JWindow(SwingUtilities.getWindowAncestor(this));
        winBuscarProd.setFocusableWindowState(false);
        winBuscarProd.setAlwaysOnTop(true);
        winBuscarProd.add(new JScrollPane(listBuscarProd));

        txtBuscarProd.getDocument().addDocumentListener(alCambiar(this::buscarProductoIncremental));
        txtBuscarProd.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { ocultarSugerenciasDeProducto(); }
        });
        txtBuscarProd.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) ocultarSugerenciasDeProducto();
            }
        });
    }

    /**
     * Un renglón de la compra, como en el carrito del Punto de Venta: nombre, − cantidad +, costo
     * unitario, subtotal y X. "−" con una sola unidad quita el renglón; al escribir la cantidad y
     * pulsar Enter, 0 o menos lo quita.
     */
    private JPanel renglon(CompraDetalle detalle) {
        String nombre = detalle.getProducto() != null ? detalle.getProducto().getNombre() : "Producto";
        return CarritoDeProductos.renglon(nombre, detalle.getCantidad(), detalle.getPrecioUnitario(), detalle.getSubtotal(),
            () -> {
                if (detalle.getCantidad() <= 1) detallesList.remove(detalle);
                else detalle.setCantidad(detalle.getCantidad() - 1);
                redibujarRenglones();
            },
            () -> { detalle.setCantidad(detalle.getCantidad() + 1); redibujarRenglones(); },
            cantidad -> {
                if (cantidad <= 0) detallesList.remove(detalle);
                else detalle.setCantidad(cantidad);
                redibujarRenglones();
            },
            () -> { detallesList.remove(detalle); redibujarRenglones(); });
    }

    // ── Helpers de UI ──────────────────────────────────────────────
    // Construyen y alinean componentes visuales; no tienen lógica de negocio, salvo el análisis de montos.
    /** Igual que campo(String, JComponent), con la etiqueta asociada al control y Alt+tecla. */
    private JPanel campo(String label, JComponent comp, JComponent control, int tecla) {
        JPanel panel = campo(label, comp);
        JLabel etiqueta = (JLabel) ((BorderLayout) panel.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        etiqueta.setLabelFor(control);
        etiqueta.setDisplayedMnemonic(tecla);
        Accesibilidad.nombreExplicito(control, "PROVEEDOR".equals(label) ? "Proveedor" : "Número de factura");
        return panel;
    }

    /** Un campo con su título arriba. */
    private JPanel campo(String label, JComponent comp) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.add(tituloDeSeccion(label), BorderLayout.NORTH);
        panel.add(comp, BorderLayout.CENTER);
        return panel;
    }

    // Fila de un método de pago activo: el código de la forma, su panel visual y el campo donde se escribe el monto.
    private static class MetodoRow {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        // true si el usuario escribió el monto: entonces el sistema ya no lo reajusta solo.
        boolean editadoManualmente = false;
    }
}
