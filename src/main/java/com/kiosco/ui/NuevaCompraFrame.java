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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// CARGA una compra a un proveedor: la mercadería que entra y cómo se paga.
//
// Al registrarla, el stock sube.
// Ejemplo: Distribuidora Norte, factura A-0001-123 → 24 Helados palito frutilla a $1.500 →
// Efectivo $10.000 + "A cuenta" $26.000 → vence 10/12 → Registrar → stock +24, salen $10.000 de
// la caja y se le deben $26.000 (aparece en Cuentas a Pagar).
// - Arriba: proveedor (con "+" para crear uno), número de factura y vencimiento de la deuda.
// - Izquierda: buscador de productos, "Nuevo (+)" y el carrito, igual que en Ventas.
// - Derecha: total y formas de pago: Efectivo, Transferencia y "A cuenta" (lo que se queda
//   debiendo). "Registrar" se prende cuando las formas suman el total.
// CompraService vuelve a revisar todo (permiso COMPRAS_NUEVA) y guarda junto compra, productos,
// stock, pagos y caja.
//
// Mapa del archivo:
// - NuevaCompraFrame: Arma la pantalla y carga los proveedores.
// LÓGICA (lo que hace la pantalla):
// - activarMedioDePago: Prende o apaga una forma de pago.
// - abonado: Lo que se paga ahora: la suma de las formas, sin "A cuenta".
// - sumaMetodos: La suma de todas las formas elegidas (vacío o mal escrito cuenta como 0).
// - alCambiarMonto: Cuando cambia el monto de una forma: si lo escribió el usuario, esa forma
//   queda "a mano" y las demás se reacomodan para cubrir el resto.
// - actualizarMontosAutomaticos: Vuelve a calcular el monto de las formas que no se tocaron a
//   mano: el total menos lo de las demás.
// - restanteSugerido: Lo que falta pagar (nunca negativo): lo que se propone al prender otra
//   forma.
// - actualizarEstadoDelPago: Recalcula lo pagado y lo que se debe, y prende "Registrar" con la
//   misma regla que COBRAR en Ventas: hay productos y las formas suman exactamente el total.
// - cargarProveedores: Llena la lista con los proveedores activos (a uno dado de baja no se le
//   compra).
// - crearProveedor: Botón "+" de proveedor: crea uno sin salir y lo deja elegido.
// - seleccionarProveedor: Deja elegido en la lista el proveedor recién creado (por id).
// - crearProducto: Botón "Nuevo (+)": crea un producto con lo mínimo (ProductoRapidoDialog) y lo
//   agrega a la compra.
// - buscarProductoIncremental: Mientras se tipea, busca productos activos por nombre o código y
//   muestra la lista abajo del campo (hasta 8).
// - ocultarSugerenciasDeProducto: Esconde la lista de sugerencias.
// - costoSugerido: El costo que se propone: el último costo del producto, o null si no tiene.
// - agregarProducto: Agrega un producto a la compra.
// - limpiarProductos: "Limpiar carrito": saca todos los productos (para sacar uno, su X).
// - redibujarRenglones: Vuelve a dibujar el carrito y recalcula el total.
// - prepararNuevaCompra: Deja la pantalla lista para otra compra, sin cerrarla: sin productos, sin
//   pagos y sin factura.
// - calcularTotal: Suma los subtotales, actualiza subtotal y total, y recalcula el pago.
// - guardarCompra: Botón "Registrar compra".
// - alCambiar: Hace algo cada vez que cambia el texto de un campo.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma la ventana de Nueva Compra.
// - armarPanelIzquierdo: Columna izquierda: buscador de productos y los renglones de la compra,
//   igual que el carrito del Punto de Venta: cada uno con − cantidad + y X para quitarlo, y
//   "Limpiar carrito" para vaciar todo.
// - armarPanelDerecho: La columna del pago (igual que en el Punto de Venta), de arriba a abajo:
// - armarBotonesDePago: Un botón de selección múltiple por cada medio con el que se le paga a un
//   proveedor (MedioPago.paraCompras()) y "A cuenta" (lo que queda a deber).
// - construirMedioDePago: Arma la fila de una forma de pago: nombre, campo de monto (recalcula al
//   tipear) y botón para quitarla.
// - etiquetaForma: Texto visible de una forma: "A cuenta" o la etiqueta del medio de pago.
// - configurarAutocompleteProducto: Prepara el buscador de productos con sugerencias.
// - renglon: Un renglón de la compra, como en el carrito del Punto de Venta: nombre, − cantidad +,
//   costo unitario, subtotal y X.
// - campo: Un campo con su título arriba y su Alt+letra.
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
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - JSpinner: un campo con flechitas para subir o bajar (lo usamos para fechas).
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - JOptionPane: los cartelitos de aviso o de pregunta (Aceptar / Sí / No).
// - KeyEvent.VK_X / mnemónico: el atajo Alt+X.
// - setEnabled(false): dejar algo gris (no se puede usar). setVisible(false): esconderlo.
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class NuevaCompraFrame extends JInternalFrame {

    // Los services: la pantalla arma los datos y ellos revisan y guardan.
    private final CompraService compraService;
    private final ProveedorService proveedorService;
    private final ProductoService productoService;
    // Usuario logueado: se pasa a los services para validar permisos y registrar la auditoría.
    private final Usuario usuarioActual;

    private JComboBox<Proveedor> cmbProveedor;
    private JButton btnNuevoProveedor;   // alta rápida, para no abandonar la compra
    private JTextField txtFactura;

    // Formas de pago: un botón por forma (togglesPago) y, por cada una elegida, su fila de monto
    // (metodosActivos). Ejemplo: Efectivo $10.000 y A cuenta $26.000.
    private final Map<String, JToggleButton> togglesPago = new LinkedHashMap<>();
    // true mientras el sistema escribe un monto sugerido, para no tomarlo como tipeado a mano.
    private boolean suprimirListenerMonto = false;
    private final Map<String, MetodoRow> metodosActivos = new LinkedHashMap<>();
    // "A cuenta": lo que se queda debiendo al proveedor (como el Fiado en Ventas). No es un pago:
    // va a Cuentas a Pagar. Solo existe en esta pantalla.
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

    // Arma la pantalla y carga los proveedores.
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

    // Prende o apaga una forma de pago.
    // Al prenderla aparece su fila con lo que falta pagar ya escrito; al apagarla, la fila se va.
    // Ejemplo: total $36.000, ya hay Efectivo $10.000 → se prende "A cuenta" con $26.000.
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

    // Lo que se paga ahora: la suma de las formas, sin "A cuenta".
    private BigDecimal abonado() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoRow fila : metodosActivos.values()) {
            if (!A_CUENTA.equals(fila.forma)) suma = suma.add(Formato.importeOCero(fila.txtMonto.getText()));
        }
        return suma;
    }

    // La suma de todas las formas elegidas (vacío o mal escrito cuenta como 0).
    private BigDecimal sumaMetodos() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoRow fila : metodosActivos.values()) suma = suma.add(Formato.importeOCero(fila.txtMonto.getText()));
        return suma;
    }

    // Cuando cambia el monto de una forma: si lo escribió el usuario, esa forma queda "a mano" y
    // las demás se reacomodan para cubrir el resto.
    private void alCambiarMonto(MetodoRow fila) {
        if (!suprimirListenerMonto) {
            fila.editadoManualmente = true;
            actualizarMontosAutomaticos();
        }
        actualizarEstadoDelPago();
    }

    // Vuelve a calcular el monto de las formas que no se tocaron a mano: el total menos lo de las demás.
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

    // Lo que falta pagar (nunca negativo): lo que se propone al prender otra forma.
    private BigDecimal restanteSugerido() {
        BigDecimal restante = totalActual.subtract(sumaMetodos());
        return restante.compareTo(BigDecimal.ZERO) > 0 ? restante : BigDecimal.ZERO;
    }

    // Recalcula lo pagado y lo que se debe, y prende "Registrar" con la misma regla que COBRAR en
    // Ventas: hay productos y las formas suman exactamente el total. Si algo va "A cuenta", se
    // prende la fecha de vencimiento.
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

    // Llena la lista con los proveedores activos (a uno dado de baja no se le compra).
    private void cargarProveedores() {
         try {
            List<Proveedor> lista = proveedorService.findActivos();
            cmbProveedor.removeAllItems();
            for (Proveedor proveedor : lista) cmbProveedor.addItem(proveedor);
        } catch (SQLException ex) {
            UiErrores.carga(this, "los proveedores", ex);
        }
    }

    // Botón "+" de proveedor: crea uno sin salir y lo deja elegido.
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

    // Deja elegido en la lista el proveedor recién creado (por id).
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

    // Botón "Nuevo (+)": crea un producto con lo mínimo (ProductoRapidoDialog) y lo agrega a la compra.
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

    // Mientras se tipea, busca productos activos por nombre o código y muestra la lista abajo del
    // campo (hasta 8). Si no hay texto, no hay resultados o falla, la esconde sin avisar (no corta el tipeo).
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

    // Esconde la lista de sugerencias.
    private void ocultarSugerenciasDeProducto() { if (winBuscarProd != null) winBuscarProd.setVisible(false); }

    // El costo que se propone: el último costo del producto, o null si no tiene.
    private BigDecimal costoSugerido(Producto producto) {
        BigDecimal ultimo = producto.getPrecioCompra();
        return ultimo != null && ultimo.signum() > 0 ? ultimo : null;
    }

    // Agrega un producto a la compra.
    // Ejemplo: Helado palito frutilla → pregunta cantidad (24) y costo ($1.500, propone el último).
    // 1) Si ya está, le suma una unidad (como en Ventas) y listo.
    // 2) Si es nuevo, pide cantidad (entero mayor a 0) y costo (mayor a $0, con coma o punto).
    // 3) Lo pone arriba del carrito y recalcula el total.
    private void agregarProducto(Producto producto) {
        // 1) ¿Ya está? Una unidad más.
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

    // "Limpiar carrito": saca todos los productos (para sacar uno, su X).
    private void limpiarProductos() {
        detallesList.clear();
        redibujarRenglones();
    }

    // Vuelve a dibujar el carrito y recalcula el total.
    private void redibujarRenglones() {
        pRenglones.removeAll();
        for (CompraDetalle detalle : detallesList) pRenglones.add(renglon(detalle));
        CarritoDeProductos.mostrarDesdeArriba(pRenglones);
        calcularTotal();
    }

    // Deja la pantalla lista para otra compra, sin cerrarla: sin productos, sin pagos y sin factura.
    // El proveedor queda elegido (muchas veces se cargan varias facturas del mismo).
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

    // Suma los subtotales, actualiza subtotal y total, y recalcula el pago.
    private void calcularTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (CompraDetalle detalle : detallesList) total = total.add(detalle.getSubtotal());
        totalActual = total;
        lblSubtotal.setText(Formato.moneda(total));
        lblTotal.setText(Formato.moneda(total));
        actualizarMontosAutomaticos();
        actualizarEstadoDelPago();
    }

    // Botón "Registrar compra".
    // Ejemplo: sin factura → el campo en rojo y "Ingresá el número de factura".
    // 1) Arma un pago por cada forma (menos "A cuenta", que es lo que se debe); cada uno mayor a 0.
    // 2) Completa la compra: proveedor, factura, total y productos.
    // 3) Si se debe algo, fecha de vencimiento obligatoria y no antes de hoy; si no, sin vencimiento.
    // 4) CompraService.registrarCompra guarda todo junto (stock, pagos y caja). Bien → avisa y deja
    //    la pantalla lista para otra compra.
    // Antes: tiene que haber productos y factura. Si algo falla, avisa y la pantalla queda como estaba.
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
            // 1) Un pago por cada forma (menos "A cuenta").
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

            // 2) Completar la compra.
            Compra compra = new Compra();
            compra.setProveedor((Proveedor) cmbProveedor.getSelectedItem());
            if (compra.getProveedor() != null) compra.setProveedorId(compra.getProveedor().getId());
            compra.setNumeroFactura(txtFactura.getText().trim());
            compra.setTotalCompra(totalActual);
            compra.setDetalles(detallesList);

            // 3) Si se debe algo, vencimiento.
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

            // 4) Guardar todo junto.
            compraService.registrarCompra(compra, pagos, usuarioActual);

            Avisos.exito(this, "Compra registrada exitosamente.");
            prepararNuevaCompra();

        } catch (Exception ex) {
            UiErrores.operacion(this, "registrar la compra", ex);
        }
    }

    // Hace algo cada vez que cambia el texto de un campo.
    private DocumentListener alCambiar(Runnable accion) {
        return new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { accion.run(); }
            public void removeUpdate(DocumentEvent e) { accion.run(); }
            public void changedUpdate(DocumentEvent e) { accion.run(); }
        };
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma la ventana de Nueva Compra.
    // Ejemplo: PROVEEDOR [Distribuidora Sur][+]  N° FACTURA [A-0003-00001234]  VENCIMIENTO [..]
    //          (izquierda: productos)                  (derecha: total y pago)
    // 1) Los datos de la compra: proveedor (con "+" para dar de alta uno sin salir), factura y
    //    vencimiento de la deuda (gris hasta que quede algo a deber).
    // 2) Abajo, dos columnas: a la izquierda los productos, a la derecha el total y el pago.
    // 3) Calcular el total (arranca en $0).
    private void construirPantalla() {
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.PAGE_BACKGROUND);

        cmbProveedor = new JComboBox<>();
        txtFactura = new JTextField(15);
        // Al tipear se quita la marca de "falta la factura".
        txtFactura.getDocument().addDocumentListener(alCambiar(
            () -> Formularios.marcarError(txtFactura, null)));

        // Vencimiento de la deuda: gris hasta que quede algo a deber (ver actualizarEstadoDelPago).
        SpinnerDateModel dateModel = new SpinnerDateModel();
        txtFechaVenc = new JSpinner(dateModel);
        txtFechaVenc.setEditor(new JSpinner.DateEditor(txtFechaVenc, "dd/MM/yyyy"));
        txtFechaVenc.setEnabled(false);
        lblFechaVenc = tituloDeSeccion("VENCIMIENTO");
        lblFechaVenc.setEnabled(false);
        lblFechaVenc.setLabelFor(txtFechaVenc);
        lblFechaVenc.setDisplayedMnemonic(KeyEvent.VK_V);
        Accesibilidad.nombreExplicito(txtFechaVenc, "Fecha de vencimiento");

        // 1) Datos de la compra.
        JPanel pTop = new JPanel(new BorderLayout(0, 8));
        pTop.setOpaque(false);
        pTop.setBorder(BorderFactory.createEmptyBorder(14, 16, 6, 16));
        pTop.add(tituloDeSeccion("DATOS DE LA COMPRA"), BorderLayout.NORTH);

        JPanel pTopRow = new JPanel(new GridLayout(1, 3, 14, 0));
        pTopRow.setOpaque(false);

        // "+": dar de alta un proveedor sin salir de la compra (como el "+" de Editar Producto).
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

        // 2) Dos columnas.
        JPanel pCenter = new JPanel(new BorderLayout(14, 0));
        pCenter.setOpaque(false);
        pCenter.setBorder(BorderFactory.createEmptyBorder(0, 16, 14, 16));
        pCenter.add(armarPanelIzquierdo(), BorderLayout.CENTER);
        pCenter.add(armarPanelDerecho(), BorderLayout.EAST);
        add(pCenter, BorderLayout.CENTER);

        // 3) Total.
        calcularTotal();
    }

    // Columna izquierda: buscador de productos y los renglones de la compra, igual que el carrito
    // del Punto de Venta: cada uno con − cantidad + y X para quitarlo, y "Limpiar carrito" para vaciar todo.
    private JComponent armarPanelIzquierdo() {
        JPanel left = new JPanel(new BorderLayout(0, 12));
        left.setOpaque(false);

        // Tarjeta PRODUCTOS, igual que el carrito del Punto de Venta (ver CarritoDeProductos).
        txtBuscarProd = new JTextField();
        JButton btnLimpiar = new JButton("Limpiar carrito");
        // "Nuevo (+)": dar de alta un producto que todavía no existe, sin salir de la compra.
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

    // La columna del pago (igual que en el Punto de Venta), de arriba a abajo:
    // Ejemplo: Subtotal $50.000 / TOTAL $50.000 / FORMA DE PAGO [Efectivo] [Transferencia / QR] [A cuenta]
    // / Efectivo [20.000] / A cuenta [30.000] / ABONADO $20.000 / SALDO (DEUDA) $30.000 / [Registrar compra · $50.000]
    // 1) Subtotal y TOTAL.
    // 2) Formas de pago y, debajo, una fila con el monto por cada una elegida.
    // 3) Abajo, fijo: lo abonado, el saldo que queda a deber y "Registrar compra". No hay "Cancelar":
    //    se cierra con la X.
    private JComponent armarPanelDerecho() {
        JPanel right = ColumnaDeCobro.pila();

        // 1) Subtotal y TOTAL.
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

        // 2) Formas de pago.
        agregarFila(right, alinearIzquierda(tituloDeSeccion("FORMA DE PAGO")));
        right.add(Box.createVerticalStrut(6));
        agregarFila(right, armarBotonesDePago());
        right.add(Box.createVerticalStrut(8));

        // ...y una fila de monto por cada forma elegida.
        pMetodosContainer = new JPanel();
        pMetodosContainer.setOpaque(false);
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        agregarFila(right, pMetodosContainer);

        // 3) Pie fijo: abonado, saldo y Registrar.
        JPanel pie = ColumnaDeCobro.pila();
        lblAbonado = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("ABONADO:"), lblAbonado));
        pie.add(Box.createVerticalStrut(6));
        lblSaldo = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 22, VERDE_OK);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("SALDO (DEUDA)"), lblSaldo));
        pie.add(Box.createVerticalStrut(12));
        btnGuardar = ColumnaDeCobro.botonPrincipal("Registrar compra · " + Formato.moneda(BigDecimal.ZERO));
        btnGuardar.addActionListener(this::guardarCompra);
        agregarFila(pie, btnGuardar);

        JPanel columna = ColumnaDeCobro.columna(right, pie);
        columna.setPreferredSize(new Dimension(450, 10)); // mismo ancho que en el Punto de Venta
        return columna;
    }

    // Un botón de selección múltiple por cada medio con el que se le paga a un proveedor
    // (MedioPago.paraCompras()) y "A cuenta" (lo que queda a deber). Al marcar uno aparece
    // su fila de monto; al desmarcarlo, desaparece.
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

    // Arma la fila de una forma de pago: nombre, campo de monto (recalcula al tipear) y botón para quitarla.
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

    // Texto visible de una forma: "A cuenta" o la etiqueta del medio de pago.
    private static String etiquetaForma(String forma) {
        return A_CUENTA.equals(forma) ? "A cuenta" : FormaPago.etiqueta(forma);
    }

    // --- Sugerencias del buscador de productos (como en el Punto de Venta) ---
    // Prepara el buscador de productos con sugerencias.
    // Ejemplo: se escribe "coca" → "Coca 500   —   $800,00   (stock 10)"; clic y se agrega a la compra.
    // Muestra el último costo de compra (si no tiene, el precio de venta). La lista no se queda con el
    // cursor (se puede seguir escribiendo) y se cierra con Escape o al salir del campo.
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

    // Un renglón de la compra, como en el carrito del Punto de Venta: nombre, − cantidad +, costo
    // unitario, subtotal y X. "−" con una sola unidad quita el renglón; al escribir la cantidad y
    // pulsar Enter, 0 o menos lo quita.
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

    // ── Ayudas para armar la pantalla ───────────────────────────────
    // Un campo con su título arriba y su Alt+letra. Ejemplo: campo("N° FACTURA", txtFactura, txtFactura, KeyEvent.VK_F).
    private JPanel campo(String label, JComponent comp, JComponent control, int tecla) {
        JPanel panel = campo(label, comp);
        JLabel etiqueta = (JLabel) ((BorderLayout) panel.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        etiqueta.setLabelFor(control);
        etiqueta.setDisplayedMnemonic(tecla);
        Accesibilidad.nombreExplicito(control, "PROVEEDOR".equals(label) ? "Proveedor" : "Número de factura");
        return panel;
    }

    // Un campo con su título arriba.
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
