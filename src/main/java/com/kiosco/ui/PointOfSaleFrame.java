package com.kiosco.ui;

import com.kiosco.constants.FormaPago;
import com.kiosco.constants.MedioPago;
import com.kiosco.constants.Permisos;
import com.kiosco.controller.ArmadoPagos;
import com.kiosco.controller.VentaPresenter;
import com.kiosco.controller.VentaView;
import com.kiosco.model.*;
import com.kiosco.service.*;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.CarritoDeProductos;
import com.kiosco.ui.soporte.ColumnaDeCobro;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;
import com.kiosco.util.Formato;
import com.kiosco.util.Montos;

import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.*;
import javax.swing.border.TitledBorder;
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
// MUESTRA el Punto de Venta (en inglés POS): la pantalla del mostrador donde se cobra.
//
// Ejemplo: se escanea un Helado palito frutilla (Enter) → aparece en el carrito → se elige a Ana
// Pérez → Efectivo $1.000 + Fiado $500 → COBRAR → se guarda la venta y sale el ticket.
// - Izquierda: el cliente (opcional; sin cliente es "Consumidor Final"), el buscador de productos
//   por nombre o código (con un solo resultado, Enter lo agrega) y el carrito (− cantidad + y X).
// - Derecha: la columna de cobro (igual que Nueva Compra): subtotal, descuento, deuda anterior
//   (si la suma), TOTAL, las formas de pago y, abajo, lo pagado, el vuelto o lo que falta, y COBRAR.
// Formas de pago: Efectivo, Transferencia / QR y Fiado (la deuda queda a nombre del cliente). Se
// pueden usar varias a la vez; cada una se llena sola con lo que falta. Fiado solo con cliente.
// Patrón MVP: esta pantalla es la Vista (dibuja y avisa qué tocó el usuario); VentaPresenter
// maneja la venta; VentaService revisa las reglas (permiso, caja abierta, stock, tope de
// descuento) y guarda todo junto.
//
// Mapa del archivo:
// - PointOfSaleFrame: Arma la pantalla: el presenter con sus services, los datos de transferencia
//   de Configuración, la pantalla y una venta nueva.
// LÓGICA (lo que hace la pantalla):
// - sincronizarBotonFiado: Fiado se prende solo si hay cliente (sin cliente no hay a quién
//   anotarle la deuda).
// - buscarClienteMientrasEscribe: Con cada letra en el buscador de cliente: vacío → saca el
//   cliente (Consumidor Final); menos de 2 letras → todavía no busca; 2 o más → muestra la lista.
// - seleccionarClienteDelPopup: Eligió un cliente de la lista: escribe su nombre (sin volver a
//   buscar) y lo pone en la venta.
// - abrirNuevoCliente: Botón para crear un cliente sin salir: si se guarda, queda en la venta.
// - buscarProductoEscrito: Busca productos con lo escrito y muestra la lista.
// - abrirNuevoProducto: Botón "Nuevo (+)": crea un producto sin salir (ProductoRapidoDialog
//   suelto).
// - recalcularTotales: Vuelve a calcular los totales (el presenter recalcula el descuento en
//   porcentaje).
// - vaciarCarrito: "Limpiar carrito": saca todos los productos, uno por uno, con el presenter (no
//   toca cliente ni descuento).
// - pedirDescuento: Botón "Aplicar" del descuento en porcentaje.
// - quitarDescuento: Botón "Quitar": saca el descuento y vacía el campo.
// - activarMedioDePago: Prende o apaga una forma de pago.
// - alCambiarMonto: Cuando cambia el monto de una forma: si lo escribió el usuario, queda "a mano"
//   y las demás se reacomodan para cubrir el resto.
// - actualizarMontosAutomaticos: Cuando cambia el total, vuelve a proponer el monto de las formas
//   que no se tocaron a mano (así no queda un monto viejo y se cobra de menos).
// - restanteSugerido: Lo que falta cobrar (nunca negativo), a centavos.
// - sumaMetodos: La suma de todas las formas (vacío o mal escrito cuenta como 0).
// - actualizarEstadoDelCobro: Recalcula lo pagado y el vuelto (o lo que falta), y prende o apaga
//   COBRAR.
// - cobrar: Botón COBRAR.
// - construirPago: Arma el pago de una forma que no es efectivo.
// - resetearVista: Deja la pantalla como al empezar una venta: carrito, cliente (Consumidor
//   Final), importes, descuento y formas de pago en blanco, y el cursor en el buscador de
//   productos.
// - mostrarMensaje: Muestra un aviso (un instante después: la venta ya terminó y no hay que frenar
//   el botón).
// - mostrarError: Pedido del presenter (VentaView): muestra un error.
// - mostrarAdvertencia: Pedido del presenter (VentaView): muestra una advertencia.
// - confirmarAccion: Pedido del presenter (VentaView): pregunta Sí / No y devuelve la respuesta.
// - mostrarTicket: Abre la vista previa del ticket (un instante después; la venta ya está
//   guardada).
// - actualizarCarrito: Vuelve a dibujar el carrito (lo último agregado arriba), actualiza la
//   cantidad de unidades y recalcula el cobro.
// - enfocarBusquedaProducto: Vacía el buscador de productos y le pone el cursor, listo para el
//   próximo producto.
// - mostrarInfoCliente: Muestra el cliente de la venta; si debe, en rojo con el monto.
// - preguntarPagarDeudaAnterior: Pregunta si suma al total lo que el cliente ya debía, para
//   cobrarlo junto.
// - actualizarTotales: Actualiza subtotal, descuento, deuda anterior y total, y vuelve a proponer
//   los montos no tocados a mano.
// - actualizarListaPagos: Guarda cuántos pagos tiene la venta (para sacarlos antes de otro intento
//   de cobro).
// - limpiarCampoMontoPago: Acá no hay un solo campo de monto: solo se recalcula el cobro.
// DISEÑO (cómo se ve):
// - construirPantalla: Divide la ventana en dos: a la izquierda cliente y carrito; a la derecha el
//   cobro.
// - armarPanelIzquierdo: La zona izquierda, de arriba a abajo: 1) Cliente (opcional).
// - armarPanelCliente: El recuadro "Cliente (opcional)".
// - armarProductos: Tarjeta PRODUCTOS, igual que en Nueva Compra (ver CarritoDeProductos):
//   buscador por nombre o código con autocompletado, alta rápida, "Limpiar carrito", encabezado de
//   columnas y un renglón por producto.
// - armarPieIzquierdo: Pie: cantidad de unidades.
// - armarPanelDerecho: La columna de cobro (igual que en Nueva Compra), de arriba a abajo:
// - armarDescuento: Descuento en porcentaje: campo, Aplicar y Quitar en una sola fila.
// - armarBotonesDePago: Un botón por medio de pago que se ofrece al vender (ver MedioPago), chicos
//   y en una fila.
// - armarBotonCobrar: COBRAR: el mismo botón que "Registrar compra"; deshabilitado hasta que el
//   pago cubra el total.
// - agregarBotonDePago: Botón de un medio de pago, con su etiqueta.
// - construirMedioDePago: La fila de una forma de pago: nombre, monto y X.
// - datoChico: Dato de ayuda en letra chica y gris, debajo de una forma de pago.
// - filaExtra: Fila con una etiqueta y un campo, para los datos extra de cada forma de pago.
// - etiqueta: Texto visible de una forma de pago (fuente única: FormaPago.etiqueta).
// - armarPagos: Los pagos que se guardarían con lo escrito ahora (ver ArmadoPagos).
// - filaCarrito: Un renglón del carrito (ver CarritoDeProductos).
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JCheckBox / JRadioButton / JToggleButton: casilla, opción única, botón que queda apretado.
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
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
// - Map: una lista de pares "clave → valor", como un diccionario (ej. venta 124 → sus pagos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - null: "nada" (no hay valor).
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class PointOfSaleFrame extends JInternalFrame implements VentaView {

    // El presenter: maneja la venta en curso (carrito, cliente, descuento, pagos).
    private final VentaPresenter presenter;
    // El cajero: queda en la venta y se usa para los permisos y el tope de descuento.
    private final Usuario usuarioActual;

    // El tipo de todas las ventas de esta pantalla: "VENTA". (Ventas viejas pueden tener otro texto.)
    private static final String TIPO_VENTA = "VENTA";

    // --- Izquierda ---
    // suprimirBusquedaCliente evita que el cambio de texto hecho por el propio código dispare otra búsqueda;
    // clienteSeleccionado indica si hay un cliente real (habilita Fiado).
    // --- Izquierda ---
    private JTextField txtBuscarCli;
    private JLabel lblDatosCliente;
    private Autocomplete<Cliente> autoCli;
    private boolean suprimirBusquedaCliente = false;
    private boolean clienteSeleccionado = false;

    private JTextField txtBuscarProd;
    private Autocomplete<Producto> autoProd;

    // CBU y alias de Configuración: se muestran al cobrar por transferencia y se guardan en el pago.
    // Se leen una vez, al abrir la pantalla.
    private final ConfiguracionService configService = new ConfiguracionService();
    private String cbuConfig = "";
    private String aliasConfig = "";
    private String bancoConfig = "";

    private JPanel pCarritoRows;
    private JLabel lblContadorItems;
    // Copia de los renglones que informó el presenter; sirve para saber si el carrito está vacío y para vaciarlo.
    private List<VentaDetalle> carritoActual = new ArrayList<>();

    // --- Derecha (resumen) ---
    private JLabel lblSubtotal, lblDescMonto, lblDeudaMonto, lblTotal;
    // Fila de deuda anterior: solo se ve si el cliente acepta sumarla al total.
    private JComponent filaDeuda;
    // Importes vigentes informados por el presenter (BigDecimal para no perder centavos): suma de
    // renglones, total a cobrar (con descuento y deuda anterior aceptada) y descuento en pesos.
    private BigDecimal subtotalActual = BigDecimal.ZERO;
    private BigDecimal totalActual = BigDecimal.ZERO;
    private BigDecimal descuentoActual = BigDecimal.ZERO;

    // --- Descuento ---
    private JTextField txtDescPorcentaje;

    // --- Formas de pago (toggle) ---
    // botonesMetodo: un botón por forma de pago. metodosActivos: las formas hoy elegidas, con su fila de monto
    // y datos extra (se mantienen en el orden en que se activaron).
    private final Map<String, JToggleButton> botonesMetodo = new LinkedHashMap<>();
    private final Map<String, MetodoPago> metodosActivos = new LinkedHashMap<>();
    // true mientras el programa escribe un monto sugerido: así no se confunde con uno escrito a mano.
    private boolean suprimirListenerMonto = false;
    private JPanel pMetodosContainer;
    // Abajo de las formas: lo abonado y el vuelto o lo que falta (con su título).
    private JLabel lblAbonado, lblTituloVuelto, lblVuelto;
    private JButton btnCobrar;

    // Permite limpiar los pagos cargados en un intento de cobro anterior antes de volver a cargarlos.
    private int pagoCount = 0; // cantidad de Pago en la venta (sincronizado por actualizarListaPagos)

    // Arma la pantalla: el presenter con sus services, los datos de transferencia de Configuración,
    // la pantalla y una venta nueva.
    public PointOfSaleFrame(Usuario usuarioActual) {
        super("Punto de Venta", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.presenter = new VentaPresenter(
            this, usuarioActual,
            new VentaService(), new ProductoService(),
            new ClienteService(), new CuentaCorrienteService());
        // Datos de transferencia (CBU, alias, banco).
        this.cbuConfig = configService.getString("cbu", "");
        this.aliasConfig = configService.getString("alias", "");
        this.bancoConfig = configService.getString("banco_transferencia", "");
        construirPantalla();
        this.presenter.iniciarNuevaVenta();
        this.presenter.setTipoVenta(TIPO_VENTA);
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Fiado se prende solo si hay cliente (sin cliente no hay a quién anotarle la deuda).
    // Se llama al armar la pantalla, al elegir cliente y al limpiar la venta. Si se apaga con Fiado
    // elegido, también se saca su fila (no queda un fiado sin cliente).
    private void sincronizarBotonFiado() {
        JToggleButton btnFiado = botonesMetodo.get(MedioPago.FIADO.getCodigo());
        if (btnFiado == null) return;
        btnFiado.setEnabled(clienteSeleccionado);
        if (!clienteSeleccionado && btnFiado.isSelected()) {
            btnFiado.setSelected(false);
            activarMedioDePago(MedioPago.FIADO.getCodigo(), false);
        }
    }

    // ─── Cliente ───
    // Con cada letra en el buscador de cliente: vacío → saca el cliente (Consumidor Final); menos de
    // 2 letras → todavía no busca; 2 o más → muestra la lista. Ejemplo: "an" → [Ana Pérez].
    private void buscarClienteMientrasEscribe() {
        if (suprimirBusquedaCliente) return;
        String texto = txtBuscarCli.getText().trim();
        if (texto.isEmpty()) { autoCli.ocultar(); presenter.quitarCliente(); return; }
        if (texto.length() < 2) { autoCli.ocultar(); return; }
        autoCli.mostrar(presenter.buscarClientes(texto));
    }

    // Eligió un cliente de la lista: escribe su nombre (sin volver a buscar) y lo pone en la venta.
    private void seleccionarClienteDelPopup(Cliente cliente) {
        suprimirBusquedaCliente = true;
        txtBuscarCli.setText(cliente.getNombreCompleto());
        suprimirBusquedaCliente = false;
        autoCli.ocultar();
        presenter.setClienteEnVenta(cliente);
    }

    // Botón para crear un cliente sin salir: si se guarda, queda en la venta.
    private void abrirNuevoCliente() {
        Cliente nuevo = new Cliente();
        ClienteDialog dialogo = new ClienteDialog(SwingUtilities.getWindowAncestor(this), "Nuevo Cliente", nuevo);
        dialogo.setVisible(true);
        if (dialogo.isConfirmed()) presenter.guardarNuevoClienteYSetear(dialogo.getCliente());
    }

    // ─── Producto ───
    // Busca productos con lo escrito y muestra la lista. Se llama con cada tecla y con Enter (lo que
    // hace el lector de código de barras al terminar). enterDirecto = true: si hay uno solo, lo agrega.
    private void buscarProductoEscrito(boolean enterDirecto) {
        String texto = txtBuscarProd.getText().trim();
        if (texto.isEmpty()) { autoProd.ocultar(); return; }
        List<Producto> cand = presenter.buscarProductos(texto);
        if (enterDirecto && cand.size() == 1) {
            autoProd.ocultar();
            presenter.agregarProductoSeleccionado(cand.get(0));
            return;
        }
        autoProd.mostrar(cand);
    }

    // Botón "Nuevo (+)": crea un producto sin salir (ProductoRapidoDialog suelto). Pide el stock
    // inicial: sin él no se le podría vender (salvo el administrador).
    private void abrirNuevoProducto() {
        ProductoRapidoDialog dialog =
            ProductoRapidoDialog.suelto(SwingUtilities.getWindowAncestor(this));
        dialog.setVisible(true);
        if (!dialog.isConfirmado()) return;
        try {
            Producto guardado = new ProductoService()
                .save(dialog.getProducto(), usuarioActual);
            presenter.agregarProductoDirecto(guardado);
        } catch (Exception ex) {
            UiErrores.operacion(this, "guardar el producto", ex);
        }
    }

    // ─── Carrito ───
    // Vuelve a calcular los totales (el presenter recalcula el descuento en porcentaje).
    private void recalcularTotales() { presenter.refrescarTotales(); }

    // "Limpiar carrito": saca todos los productos, uno por uno, con el presenter (no toca cliente ni descuento).
    private void vaciarCarrito() {
        // Quita todas las filas usando el API público (no toca cliente ni descuento).
        while (!carritoActual.isEmpty()) {
            presenter.quitarArticulo(0);
        }
    }

    // ─── Descuento ───
    // Botón "Aplicar" del descuento en porcentaje.
    // Ejemplo: 10% sobre $3.000 → $300 de descuento.
    // 1) Mayor a cero (coma o punto).
    // 2) Se pasa a pesos sobre el subtotal (redondeo a centavos, igual que el service).
    // 3) No más del tope del rol (el administrador no tiene tope).
    // 4) No más que el subtotal.
    // Se guarda el porcentaje: si después cambia el carrito, se recalcula. VentaService lo vuelve a
    // revisar al cobrar.
    private void pedirDescuento() {
        try {
            String porcentaje = txtDescPorcentaje.getText().trim();
            if (porcentaje.isEmpty()) { mostrarError("Ingresá el porcentaje de descuento."); return; }
            BigDecimal porc = Formato.parsearImporte(porcentaje);
            if (porc.compareTo(BigDecimal.ZERO) <= 0) { mostrarError("El descuento debe ser mayor a cero."); return; }
            BigDecimal monto = Montos.porcentaje(subtotalActual, porc);
            BigDecimal maximo = new VentaService().descuentoMaximoPermitido(usuarioActual, subtotalActual);
            if (maximo != null && monto.compareTo(maximo) > 0) {
                mostrarError("El descuento máximo permitido es " + new VentaService().porcentajeTopeParaMostrar(usuarioActual)
                    + " % (" + Formato.moneda(maximo) + "). Para un descuento mayor, "
                    + "que lo autorice un administrador.");
                return;
            }
            if (monto.compareTo(subtotalActual) > 0) { mostrarError("El descuento no puede superar el subtotal."); return; }
            presenter.aplicarDescuentoPorcentaje(porc);
        } catch (Exception e) {
            mostrarError("Descuento inválido");
        }
    }

    // Botón "Quitar": saca el descuento y vacía el campo.
    private void quitarDescuento() {
        txtDescPorcentaje.setText("");
        presenter.aplicarDescuento(BigDecimal.ZERO);
    }

    // ─── Formas de pago ───
    // Prende o apaga una forma de pago.
    // Prender: Fiado sin cliente → avisa y no se prende; si no, aparece su fila con lo que falta
    // cobrar, ya seleccionado (si sirve, listo; si no, se escribe encima).
    // Apagar: se saca su fila. Siempre se recalcula el cobro.
    private void activarMedioDePago(String forma, boolean on) {
        if (on) {
            if (MedioPago.requiereCliente(forma) && !clienteSeleccionado) {
                Avisos.advertencia(this, "Seleccioná un cliente para usar Fiado.");
                botonesMetodo.get(forma).setSelected(false);
                return;
            }
            MetodoPago metodo = construirMedioDePago(forma);
            metodosActivos.put(forma, metodo);
            pMetodosContainer.add(metodo.panel);
            // Sugerir el restante (o el total si es el primero)
            suprimirListenerMonto = true;
            metodo.txtMonto.setText(Formato.numero(restanteSugerido()));
            suprimirListenerMonto = false;
            metodo.editadoManualmente = false;
            // Se deja el monto seleccionado (no solo enfocado): el monto sugerido casi siempre
            // sirve; si no, tipear lo reemplaza directamente sin tener que borrarlo antes.
            metodo.txtMonto.requestFocusInWindow();
            metodo.txtMonto.selectAll();
        } else {
            MetodoPago quitado = metodosActivos.remove(forma);
            if (quitado != null) pMetodosContainer.remove(quitado.panel);
            // Lo que cubría la forma quitada lo vuelven a cubrir las sugeridas (no tipeadas a mano).
            actualizarMontosAutomaticos();
        }
        pMetodosContainer.revalidate(); pMetodosContainer.repaint();
        actualizarEstadoDelCobro();
    }

    // Cuando cambia el monto de una forma: si lo escribió el usuario, queda "a mano" y las demás se
    // reacomodan para cubrir el resto.
    private void alCambiarMonto(MetodoPago metodo) {
        if (!suprimirListenerMonto) {
            metodo.editadoManualmente = true;
            actualizarMontosAutomaticos();
        }
        actualizarEstadoDelCobro();
    }

    // Cuando cambia el total, vuelve a proponer el monto de las formas que no se tocaron a mano (así
    // no queda un monto viejo y se cobra de menos).
    private void actualizarMontosAutomaticos() {
        for (MetodoPago metodo : metodosActivos.values()) {
            if (metodo.editadoManualmente) continue;
            BigDecimal otros = BigDecimal.ZERO;
            for (MetodoPago otro : metodosActivos.values()) {
                if (otro != metodo) otros = otros.add(Formato.importeOCero(otro.txtMonto.getText()));
            }
            BigDecimal sugerido = totalActual.subtract(otros);
            if (sugerido.compareTo(BigDecimal.ZERO) < 0) sugerido = BigDecimal.ZERO;
            String texto = Formato.numero(sugerido.setScale(2, RoundingMode.HALF_UP));
            if (!texto.equals(metodo.txtMonto.getText())) {
                suprimirListenerMonto = true;
                metodo.txtMonto.setText(texto);
                suprimirListenerMonto = false;
            }
        }
    }

    // Lo que falta cobrar (nunca negativo), a centavos.
    private BigDecimal restanteSugerido() {
        BigDecimal suma = sumaMetodos();
        BigDecimal restante = totalActual.subtract(suma);
        return restante.compareTo(BigDecimal.ZERO) > 0 ? restante.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    // La suma de todas las formas (vacío o mal escrito cuenta como 0).
    private BigDecimal sumaMetodos() {
        BigDecimal suma = BigDecimal.ZERO;
        for (MetodoPago metodo : metodosActivos.values()) suma = suma.add(Formato.importeOCero(metodo.txtMonto.getText()));
        return suma;
    }

    // Recalcula lo pagado y el vuelto (o lo que falta), y prende o apaga COBRAR.
    // Ejemplo: total $3.000, Efectivo $5.000 → "VUELTO $2.000" en verde.
    // - VUELTO (verde): lo escrito cubre el total.
    // - FALTA (rojo): no alcanza.
    // - SOBRA (rojo): sobra en una forma que no da vuelto (transferencia o fiado).
    // COBRAR se prende con carrito, al menos una forma y el total cubierto (regla de ArmadoPagos).
    private void actualizarEstadoDelCobro() {
        BigDecimal total = totalActual;
        boolean carritoVacio = carritoActual.isEmpty();
        BigDecimal suma = sumaMetodos();
        BigDecimal diferencia = suma.subtract(total);
        boolean falta = diferencia.signum() < 0;
        ArmadoPagos.Resultado armado = metodosActivos.isEmpty() ? null : armarPagos(total);
        boolean cubierto = armado != null && armado.esValido();

        lblAbonado.setText(Formato.moneda(suma));
        // "SOBRA" solo si de verdad sobra plata (no con todo en $0, como con el carrito vacío).
        boolean sobraSinEfectivo = diferencia.signum() > 0 && armado != null && !cubierto;
        lblTituloVuelto.setText(falta ? "FALTA" : sobraSinEfectivo ? "SOBRA" : "VUELTO");
        lblVuelto.setText(Formato.moneda(diferencia.abs()));
        lblVuelto.setForeground(falta || sobraSinEfectivo ? Theme.TEXT_DANGER : Theme.TEXT_OK);

        btnCobrar.setText("COBRAR · " + Formato.moneda(total));
        btnCobrar.setEnabled(!carritoVacio && cubierto);
    }

    // ─── Cobrar ───
    // Botón COBRAR.
    // 1) Sin productos, nada. Sin forma de pago → "Elegí una forma de pago."
    // 2) ArmadoPagos pasa lo escrito a pagos: transferencia y fiado por lo escrito; efectivo solo por
    //    lo que falta (el vuelto no entra a la caja). Si no alcanza, dice cuánto falta.
    // 3) Saca los pagos de un intento anterior y pone los nuevos.
    // 4) Cursor de espera y COBRAR apagado (así un doble clic no cobra dos veces); el presenter
    //    termina la venta. Si falla, la venta sigue abierta para volver a intentar.
    private void cobrar() {
        if (carritoActual.isEmpty()) return;
        presenter.setTipoVenta(TIPO_VENTA);

        // 1) ¿Hay forma de pago?
        if (metodosActivos.isEmpty()) { mostrarError("Elegí una forma de pago."); return; }
        // 2) Armar los pagos.
        ArmadoPagos.Resultado armado = armarPagos(totalActual);
        if (!armado.esValido()) { mostrarError(armado.getError()); return; }
        List<Pago> aRegistrar = armado.getPagos();

        // 3) Sacar los de un intento anterior (un cobro rechazado deja la venta abierta) y poner los nuevos.
        while (pagoCount > 0) presenter.quitarPago(0);
        for (Pago pago : aRegistrar) presenter.agregarPago(pago);
        // 4) Cursor de espera y COBRAR apagado; el presenter termina la venta.
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        btnCobrar.setEnabled(false);
        try {
            presenter.finalizarVenta();
        } finally {
            setCursor(Cursor.getDefaultCursor());
            actualizarEstadoDelCobro(); // vuelve a habilitar COBRAR si corresponde
        }
    }

    // Arma el pago de una forma que no es efectivo. Si pide referencia, guarda la escrita (opcional)
    // y el CBU/alias y banco de Configuración.
    private Pago construirPago(MetodoPago metodo, BigDecimal monto) {
        Pago pago = new Pago(metodo.forma, monto);
        if (metodo.txtReferencia != null) {
            String ref = metodo.txtReferencia.getText().trim();
            if (!ref.isEmpty()) pago.setReferencia(ref);
            String cbu = !cbuConfig.isEmpty() ? cbuConfig : aliasConfig;
            if (!cbu.isEmpty()) pago.setCbu(cbu);
            if (!bancoConfig.isEmpty()) pago.setBanco(bancoConfig);
        }
        return pago;
    }

    // ─── Lo que pide el presenter (VentaView) ───
    // Lo que el presenter le pide a la pantalla (VentaView).

    // Deja la pantalla como al empezar una venta: carrito, cliente (Consumidor Final), importes,
    // descuento y formas de pago en blanco, y el cursor en el buscador de productos.
    @Override
    public void resetearVista() {
        carritoActual = new ArrayList<>();
        if (pCarritoRows != null) { pCarritoRows.removeAll(); pCarritoRows.revalidate(); pCarritoRows.repaint(); }
        if (lblContadorItems != null) lblContadorItems.setText("Items: 0");

        lblDatosCliente.setText("Consumidor Final");
        lblDatosCliente.setForeground(Theme.TEXT_PRIMARY);
        clienteSeleccionado = false;
        if (txtBuscarCli != null) { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; }
        if (txtBuscarProd != null) txtBuscarProd.setText("");

        lblSubtotal.setText(Formato.moneda(BigDecimal.ZERO)); lblTotal.setText(Formato.moneda(BigDecimal.ZERO));
        subtotalActual = BigDecimal.ZERO; totalActual = BigDecimal.ZERO; descuentoActual = BigDecimal.ZERO;
        if (txtDescPorcentaje != null) txtDescPorcentaje.setText("");
        lblDescMonto.setText("-" + Formato.moneda(BigDecimal.ZERO));
        filaDeuda.setVisible(false);

        // Formas de pago, apagadas.
        for (String forma : new ArrayList<>(metodosActivos.keySet())) {
            JToggleButton boton = botonesMetodo.get(forma);
            if (boton != null) boton.setSelected(false);
        }
        metodosActivos.clear();
        if (pMetodosContainer != null) { pMetodosContainer.removeAll(); pMetodosContainer.revalidate(); pMetodosContainer.repaint(); }
        sincronizarBotonFiado(); // la venta nueva arranca sin cliente
        actualizarEstadoDelCobro();

        if (autoCli != null) autoCli.ocultar();
        if (autoProd != null) autoProd.ocultar();
        if (txtBuscarProd != null) txtBuscarProd.requestFocus();
    }

    // Cuadros de diálogo estándar: información, error, advertencia y confirmación sí/no.
    // Muestra un aviso (un instante después: la venta ya terminó y no hay que frenar el botón).
    @Override public void mostrarMensaje(String mensaje) { SwingUtilities.invokeLater(() -> Avisos.exito(this, mensaje)); }
    // Pedido del presenter (VentaView): muestra un error.
    @Override public void mostrarError(String e) {
        // Si el error llega mientras se cobra, el cursor de espera no tiene que quedar puesto
        // mientras el aviso está abierto.
        setCursor(Cursor.getDefaultCursor());
        Avisos.error(this, e);
    }
    // Pedido del presenter (VentaView): muestra una advertencia.
    @Override public void mostrarAdvertencia(String mensaje) { Avisos.advertencia(this, mensaje); }
    // Pedido del presenter (VentaView): pregunta Sí / No y devuelve la respuesta.
    @Override public boolean confirmarAccion(String mensaje) {
        return JOptionPane.showConfirmDialog(this, mensaje, "Confirmar", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    // Abre la vista previa del ticket (un instante después; la venta ya está guardada).
    @Override public void mostrarTicket(String textoTicket) {
        if (textoTicket == null) return;   // la venta se guardó igual; solo no hay ticket
        SwingUtilities.invokeLater(() -> TicketPreviewDialog.mostrar(textoTicket));
    }

    // Vuelve a dibujar el carrito (lo último agregado arriba), actualiza la cantidad de unidades y
    // recalcula el cobro.
    @Override
    public void actualizarCarrito(List<VentaDetalle> detalles) {
        this.carritoActual = detalles;
        pCarritoRows.removeAll();
        int items = 0;
        // Lo último agregado arriba: se recorre al revés, y cada fila guarda su índice real en la venta.
        for (int i = detalles.size() - 1; i >= 0; i--) {
            final int index = i;
            final VentaDetalle detalle = detalles.get(i);
            items += detalle.getCantidad();
            pCarritoRows.add(filaCarrito(index, detalle));
        }
        CarritoDeProductos.mostrarDesdeArriba(pCarritoRows);
        lblContadorItems.setText("Items: " + items);
        actualizarEstadoDelCobro(); // habilita/inhabilita COBRAR según carrito
    }

    // Vacía el buscador de productos y le pone el cursor, listo para el próximo producto.
    @Override public void enfocarBusquedaProducto() { txtBuscarProd.setText(""); txtBuscarProd.requestFocus(); }

    // Muestra el cliente de la venta; si debe, en rojo con el monto. Ejemplo: "Ana Pérez — debe $3.500,00".
    // También prende o apaga Fiado.
    @Override
    public void mostrarInfoCliente(String nombre, BigDecimal deudaActual) {
        clienteSeleccionado = !"Consumidor Final".equals(nombre);
        sincronizarBotonFiado();
        String texto = nombre;
        if (deudaActual != null && deudaActual.compareTo(BigDecimal.ZERO) > 0) {
            lblDatosCliente.setForeground(Theme.TEXT_DANGER);
            texto += "  [DEUDA: " + Formato.moneda(deudaActual) + "]";
        } else {
            lblDatosCliente.setForeground(Theme.TEXT_PRIMARY);
        }
        lblDatosCliente.setText(texto);
    }

    // Pregunta si suma al total lo que el cliente ya debía, para cobrarlo junto.
    // Ejemplo: "Ana Pérez debe $3.500. ¿Lo suma a esta venta?" → true si sí.
    @Override
    public boolean preguntarPagarDeudaAnterior(BigDecimal deuda) {
        int respuesta = JOptionPane.showConfirmDialog(this,
            "El cliente tiene una deuda pendiente de " + Formato.moneda(deuda)
          + ".\n¿Desea incluirla en el total a pagar ahora?",
            "Deuda pendiente", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return respuesta == JOptionPane.YES_OPTION;
    }

    // Actualiza subtotal, descuento, deuda anterior y total, y vuelve a proponer los montos no
    // tocados a mano. (pagado y faltante no se usan: esta pantalla los calcula con sus campos.)
    @Override
    public void actualizarTotales(BigDecimal sub, BigDecimal deuda, BigDecimal total, BigDecimal pagado, BigDecimal faltante) {
        this.subtotalActual = sub;
        this.totalActual = total;
        this.descuentoActual = presenter != null ? presenter.getDescuentoAplicado() : BigDecimal.ZERO;
        lblSubtotal.setText(Formato.moneda(sub));
        lblTotal.setText(Formato.moneda(total));

        boolean hayDesc = descuentoActual != null && descuentoActual.compareTo(BigDecimal.ZERO) > 0;
        lblDescMonto.setText("-" + Formato.moneda(hayDesc ? descuentoActual : BigDecimal.ZERO));

        boolean hayDeuda = deuda != null && deuda.compareTo(BigDecimal.ZERO) > 0;
        filaDeuda.setVisible(hayDeuda);
        if (hayDeuda) lblDeudaMonto.setText("+" + Formato.moneda(deuda));

        actualizarMontosAutomaticos();
        actualizarEstadoDelCobro();
    }

    // Guarda cuántos pagos tiene la venta (para sacarlos antes de otro intento de cobro).
    @Override
    public void actualizarListaPagos(List<Pago> pagos) {
        this.pagoCount = (pagos != null) ? pagos.size() : 0;
    }

    // Acá no hay un solo campo de monto: solo se recalcula el cobro.
    @Override
    public void limpiarCampoMontoPago() {
        // Sin lista de pagos en esta UI: el estado se recomputa solo.
        actualizarEstadoDelCobro();
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // ─── Armado ───
    // Divide la ventana en dos: a la izquierda cliente y carrito; a la derecha el cobro.
    // Al agrandar la ventana crece el carrito; la columna de cobro queda del mismo ancho.
    private void construirPantalla() {
        setLayout(new BorderLayout());
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, armarPanelIzquierdo(), armarPanelDerecho());
        split.setResizeWeight(1.0); // al agrandar la ventana crece el carrito; la columna de cobro queda fija
        add(split, BorderLayout.CENTER);
    }

    // La zona izquierda, de arriba a abajo:
    // 1) Cliente (opcional).
    // 2) La tarjeta PRODUCTOS: buscador y carrito.
    // 3) El pie, con la cantidad de unidades. Ejemplo: "Items: 3".
    private JComponent armarPanelIzquierdo() {
        JPanel panel = new JPanel(new BorderLayout(5, 5));

        // 1) Cliente.
        JPanel pTop = new JPanel();
        pTop.setLayout(new BoxLayout(pTop, BoxLayout.Y_AXIS));
        pTop.add(armarPanelCliente());
        panel.add(pTop, BorderLayout.NORTH);

        // 2) Productos y 3) pie.
        panel.add(armarProductos(), BorderLayout.CENTER);
        panel.add(armarPieIzquierdo(), BorderLayout.SOUTH);
        return panel;
    }

    // El recuadro "Cliente (opcional)".
    // Ejemplo: Buscar: [ana] [X] [Nuevo (+)] → aparece "Ana Pérez  (DNI 30111222)" para elegir.
    // 1) El buscador: al escribir muestra las sugerencias (nombre y DNI).
    // 2) [X] quita el cliente (la venta vuelve a "Consumidor Final"); [Nuevo (+)] da de alta uno.
    // 3) Debajo, los datos del cliente elegido (o "Consumidor Final").
    private JPanel armarPanelCliente() {
        // 1) Buscador con sugerencias.
        JPanel pCli = new JPanel(new BorderLayout(5, 2));
        pCli.setBorder(new TitledBorder("Cliente (opcional)"));
        JPanel pCliSearch = new JPanel(new BorderLayout(5, 0));
        txtBuscarCli = new JTextField();
        autoCli = new Autocomplete<>(txtBuscarCli,
            (cliente) -> cliente.getNombreCompleto() + (cliente.getDocumento() != null && !cliente.getDocumento().isEmpty() ? "  (DNI " + cliente.getDocumento() + ")" : ""),
            this::seleccionarClienteDelPopup);
        txtBuscarCli.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
            public void removeUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
            public void changedUpdate(DocumentEvent e) { buscarClienteMientrasEscribe(); }
        });
        // 2) Quitar y Nuevo.
        JButton btnLimpiarCli = new JButton("X");
        btnLimpiarCli.setToolTipText("Quitar cliente (Consumidor Final)");
        btnLimpiarCli.addActionListener(e -> { suprimirBusquedaCliente = true; txtBuscarCli.setText(""); suprimirBusquedaCliente = false; autoCli.ocultar(); presenter.quitarCliente(); });
        JButton btnNuevoCli = new JButton("Nuevo (+)");
        btnNuevoCli.addActionListener(e -> abrirNuevoCliente());
        JPanel pCliBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        pCliBtns.add(btnLimpiarCli); pCliBtns.add(btnNuevoCli);
        pCliSearch.add(Accesibilidad.etiqueta("Buscar: ", txtBuscarCli, 0), BorderLayout.WEST);
        Accesibilidad.nombreExplicito(txtBuscarCli, "Buscar cliente por nombre o documento");
        Accesibilidad.nombreExplicito(btnLimpiarCli, "Quitar cliente (Consumidor Final)");
        Accesibilidad.nombreExplicito(btnNuevoCli, "Nuevo cliente");
        pCliSearch.add(txtBuscarCli, BorderLayout.CENTER);
        pCliSearch.add(pCliBtns, BorderLayout.EAST);
        // 3) Datos del cliente.
        lblDatosCliente = new JLabel("Consumidor Final");
        lblDatosCliente.setFont(Theme.FONT_RESUMEN);
        pCli.add(pCliSearch, BorderLayout.NORTH);
        pCli.add(lblDatosCliente, BorderLayout.CENTER);
        pCli.setAlignmentX(Component.LEFT_ALIGNMENT);
        return pCli;
    }

    // Tarjeta PRODUCTOS, igual que en Nueva Compra (ver CarritoDeProductos): buscador por
    // nombre o código con autocompletado, alta rápida, "Limpiar carrito", encabezado de columnas y
    // un renglón por producto.
    private JPanel armarProductos() {
        txtBuscarProd = new JTextField();
        txtBuscarProd.addActionListener(e -> buscarProductoEscrito(true));
        autoProd = new Autocomplete<>(txtBuscarProd,
            (producto) -> producto.getNombre() + "   —   " + Formato.moneda(producto.getPrecioVenta()) + "   (stock " + producto.getStockActual() + ")",
            (producto) -> presenter.agregarProductoSeleccionado(producto));
        txtBuscarProd.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void removeUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
            public void changedUpdate(DocumentEvent e) { buscarProductoEscrito(false); }
        });
        JButton btnNuevoProd = new JButton("Nuevo (+)");
        btnNuevoProd.addActionListener(e -> abrirNuevoProducto());
        // El alta rápida pide permiso para crear productos: sin él, el botón no aparece.
        btnNuevoProd.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.PRODUCTOS_GESTION));
        JButton btnLimpiar = new JButton("Limpiar carrito");
        btnLimpiar.addActionListener(e -> vaciarCarrito());
        Accesibilidad.nombreExplicito(txtBuscarProd, "Buscar producto por nombre o código de barras");
        Accesibilidad.nombreExplicito(btnNuevoProd, "Nuevo producto");
        Accesibilidad.nombreExplicito(btnLimpiar, "Quitar todos los productos del carrito");
        pCarritoRows = new JPanel();
        return CarritoDeProductos.tarjeta(txtBuscarProd, btnNuevoProd, btnLimpiar, pCarritoRows);
    }

    // Pie: cantidad de unidades. (Sin "Cancelar Venta": hacía lo mismo que "Limpiar carrito".)
    private JPanel armarPieIzquierdo() {
        JPanel pBot = new JPanel(new BorderLayout());
        lblContadorItems = new JLabel("Items: 0");
        pBot.add(lblContadorItems, BorderLayout.WEST);
        return pBot;
    }

    // La columna de cobro (igual que en Nueva Compra), de arriba a abajo:
    // Ejemplo: Subtotal $3.000 / Descuento -$0 / TOTAL $3.000 / DESCUENTO (%) / FORMA DE PAGO
    // [Efectivo] [Transferencia / QR] [Fiado] / Efectivo [3.000] X / ABONADO $3.000 / VUELTO $0 / [COBRAR]
    // 1) Importes: subtotal, descuento (siempre a la vista, $0,00 si no hay) y "Pago de deuda" (solo
    //    si se suma deuda vieja).
    // 2) El TOTAL, grande.
    // 3) Descuento en porcentaje.
    // 4) Formas de pago: un botón por cada una y, debajo, una fila con el monto por cada elegida.
    // 5) Abajo, fijo: lo abonado, el vuelto (o lo que falta) y COBRAR (se prende solo si los pagos
    //    dan el total).
    private JComponent armarPanelDerecho() {
        JPanel right = ColumnaDeCobro.pila();

        // 1) Importes.
        lblSubtotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Subtotal:"), lblSubtotal));
        lblDescMonto = etiquetaDeValor("-" + Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_OK);
        agregarFila(right, filaEtiquetaValor(tituloDeSeccion("Descuento:"), lblDescMonto));
        lblDeudaMonto = etiquetaDeValor("", 13, Theme.TEXT_DANGER);
        filaDeuda = filaEtiquetaValor(tituloDeSeccion("Pago de deuda:"), lblDeudaMonto);
        filaDeuda.setVisible(false);
        agregarFila(right, filaDeuda);
        right.add(Box.createVerticalStrut(8));
        agregarFila(right, separador());
        right.add(Box.createVerticalStrut(8));

        // 2) TOTAL.
        JLabel capTotal = tituloDeSeccion("TOTAL:");
        capTotal.setFont(Theme.FONT_RESUMEN);
        capTotal.setForeground(Theme.TEXT_PRIMARY);
        lblTotal = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 24, Theme.TEXT_PRIMARY);
        agregarFila(right, filaEtiquetaValor(capTotal, lblTotal));
        right.add(Box.createVerticalStrut(12));

        // 3) Descuento.
        agregarFila(right, alinearIzquierda(tituloDeSeccion("DESCUENTO (%)")));
        right.add(Box.createVerticalStrut(4));
        agregarFila(right, alinearIzquierda(armarDescuento()));
        right.add(Box.createVerticalStrut(12));

        // 4) Formas de pago.
        agregarFila(right, alinearIzquierda(tituloDeSeccion("FORMA DE PAGO")));
        right.add(Box.createVerticalStrut(6));
        agregarFila(right, armarBotonesDePago());
        right.add(Box.createVerticalStrut(8));
        pMetodosContainer = new JPanel();
        pMetodosContainer.setOpaque(false);
        pMetodosContainer.setLayout(new BoxLayout(pMetodosContainer, BoxLayout.Y_AXIS));
        agregarFila(right, pMetodosContainer);

        // 5) Pie fijo: abonado, vuelto y COBRAR.
        JPanel pie = ColumnaDeCobro.pila();
        lblAbonado = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 13, Theme.TEXT_PRIMARY);
        agregarFila(pie, filaEtiquetaValor(tituloDeSeccion("ABONADO:"), lblAbonado));
        pie.add(Box.createVerticalStrut(6));
        lblTituloVuelto = tituloDeSeccion("VUELTO");
        lblVuelto = etiquetaDeValor(Formato.moneda(BigDecimal.ZERO), 22, Theme.TEXT_OK);
        agregarFila(pie, filaEtiquetaValor(lblTituloVuelto, lblVuelto));
        pie.add(Box.createVerticalStrut(12));
        agregarFila(pie, armarBotonCobrar());

        JPanel columna = ColumnaDeCobro.columna(right, pie);
        columna.setPreferredSize(new Dimension(450, 10)); // mismo ancho que en Nueva Compra
        return columna;
    }

    // Descuento en porcentaje: campo, Aplicar y Quitar en una sola fila.
    private JPanel armarDescuento() {
        JPanel pDesc = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        pDesc.setOpaque(false);
        txtDescPorcentaje = new JTextField(4);
        txtDescPorcentaje.setHorizontalAlignment(JTextField.RIGHT);
        txtDescPorcentaje.addActionListener(e -> pedirDescuento());
        JButton btnAplicarDesc = new JButton("Aplicar");
        btnAplicarDesc.addActionListener(e -> pedirDescuento());
        JButton btnQuitarDesc = new JButton("Quitar");
        btnQuitarDesc.addActionListener(e -> quitarDescuento());
        Accesibilidad.nombreExplicito(txtDescPorcentaje, "Descuento en porcentaje");
        pDesc.add(txtDescPorcentaje); pDesc.add(new JLabel("%"));
        pDesc.add(btnAplicarDesc); pDesc.add(btnQuitarDesc);
        return pDesc;
    }

    // Un botón por medio de pago que se ofrece al vender (ver MedioPago), chicos y en una fila.
    private JComponent armarBotonesDePago() {
        // Un medio nuevo en MedioPago.paraVentas() aparece acá solo, sin tocar esta pantalla.
        List<MedioPago> medios = MedioPago.paraVentas();
        JPanel pToggles = new JPanel(new GridLayout(1, medios.size(), 6, 0));
        pToggles.setOpaque(false);
        for (MedioPago medio : medios) agregarBotonDePago(pToggles, medio);
        sincronizarBotonFiado(); // arranca sin cliente, o sea apagado
        pToggles.setMaximumSize(new Dimension(Integer.MAX_VALUE, pToggles.getPreferredSize().height));
        return pToggles;
    }

    // COBRAR: el mismo botón que "Registrar compra"; deshabilitado hasta que el pago cubra el total.
    private JButton armarBotonCobrar() {
        btnCobrar = ColumnaDeCobro.botonPrincipal("COBRAR");
        btnCobrar.addActionListener(e -> cobrar());
        return btnCobrar;
    }

    // Botón de un medio de pago, con su etiqueta.
    private void agregarBotonDePago(JPanel cont, MedioPago medio) {
        String forma = medio.getCodigo();
        JToggleButton boton = ColumnaDeCobro.botonDeFormaDePago(medio.getEtiqueta());
        boton.addActionListener(e -> activarMedioDePago(forma, boton.isSelected()));
        botonesMetodo.put(forma, boton);
        cont.add(boton);
    }

    // La fila de una forma de pago: nombre, monto y X.
    // Ejemplo (Transferencia / QR):
    //   Transferencia / QR [ 2.000,00 ] X
    //      CBU: 0000003100012345678901
    //      Alias: kiosmar.centro
    //      Referencia (opcional): [ ]
    // 1) El campo del monto: cada cambio recalcula abonado y vuelto.
    // 2) La X la saca.
    // 3) Si la forma pide referencia (la transferencia), agrega debajo el CBU, el alias y el banco de
    //    Configuración (los que estén cargados), para dictárselos al cliente, y la referencia.
    // El vuelto del efectivo se ve abajo, en VUELTO.
    private MetodoPago construirMedioDePago(String forma) {
        MetodoPago metodo = new MetodoPago();
        metodo.forma = forma;
        MedioPago medio = MedioPago.desdeCodigo(forma);
        // 1) Monto.
        metodo.txtMonto = new JTextField(8);
        metodo.txtMonto.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
            public void removeUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
            public void changedUpdate(DocumentEvent e) { alCambiarMonto(metodo); }
        });
        // 2) La X.
        JButton btnX = new JButton("X");
        btnX.addActionListener(e -> { botonesMetodo.get(forma).setSelected(false); activarMedioDePago(forma, false); });

        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(ColumnaDeCobro.filaDeFormaDePago(etiqueta(forma), metodo.txtMonto, btnX));

        // 3) Datos para transferir (lo dice MedioPago, no el nombre de la forma).
        if (medio.pideReferencia()) {
            if (!cbuConfig.isEmpty()) panel.add(datoChico("CBU: " + cbuConfig));
            if (!aliasConfig.isEmpty()) panel.add(datoChico("Alias: " + aliasConfig));
            if (!bancoConfig.isEmpty()) panel.add(datoChico("Banco: " + bancoConfig));
            metodo.txtReferencia = new JTextField(10);
            panel.add(filaExtra("Referencia (opcional):", metodo.txtReferencia));
        }
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        metodo.panel = panel;
        return metodo;
    }

    // Dato de ayuda en letra chica y gris, debajo de una forma de pago.
    private JLabel datoChico(String texto) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(Theme.FONT_AYUDA);
        etiqueta.setForeground(Theme.TEXT_SECONDARY);
        etiqueta.setBorder(BorderFactory.createEmptyBorder(2, 101, 0, 0)); // alineado con el campo del monto
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);
        return etiqueta;
    }

    // Fila con una etiqueta y un campo, para los datos extra de cada forma de pago.
    private JPanel filaExtra(String etiqueta, JComponent campo) {
        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
        panel.add(Accesibilidad.etiqueta(etiqueta, campo, 0), BorderLayout.WEST);
        panel.add(campo, BorderLayout.CENTER);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return panel;
    }

    // Texto visible de una forma de pago (fuente única: FormaPago.etiqueta).
    private String etiqueta(String forma) {
        return FormaPago.etiqueta(forma);
    }

    // Los pagos que se guardarían con lo escrito ahora (ver ArmadoPagos).
    private ArmadoPagos.Resultado armarPagos(BigDecimal total) {
        List<Pago> tipeados = new ArrayList<>();
        for (MetodoPago metodo : metodosActivos.values()) tipeados.add(construirPago(metodo, Formato.importeOCero(metodo.txtMonto.getText())));
        return ArmadoPagos.armar(total, tipeados);
    }

    // Un renglón del carrito (ver CarritoDeProductos). Ejemplo: "Coca 500   − 2 +   $1.200   $2.400   X".
    // - "−" con una sola unidad quita el renglón.
    // - "+" pasa por el presenter, que revisa el stock.
    // - Escribir la cantidad y Enter: 0 o menos quita el renglón; más de lo que hay en stock no se
    //   acepta (y al cobrar el service lo vuelve a revisar).
    private JPanel filaCarrito(int index, VentaDetalle detalle) {
        Producto producto = detalle.getProducto();
        String nombre = producto != null ? producto.getNombre() : "Producto";
        return CarritoDeProductos.renglon(nombre, detalle.getCantidad(), detalle.getPrecioUnitario(), detalle.getSubtotal(),
            () -> {
                if (detalle.getCantidad() <= 1) presenter.quitarArticulo(index);
                else { detalle.setCantidad(detalle.getCantidad() - 1); recalcularTotales(); }
            },
            () -> presenter.agregarProductoSeleccionado(producto),
            cantidad -> {
                if (cantidad <= 0) { presenter.quitarArticulo(index); return; }
                if (Boolean.TRUE.equals(producto.getControlaStock()) && cantidad > producto.getStockActual()) {
                    mostrarError("Stock insuficiente (disponible " + producto.getStockActual() + ").");
                    return;
                }
                detalle.setCantidad(cantidad); recalcularTotales();
            },
            () -> presenter.quitarArticulo(index));
    }

    // Forma de pago activa en pantalla: su código, el panel visual y sus campos. La referencia es
    // null si esa forma no la usa.
    private static class MetodoPago {
        String forma;
        JPanel panel;
        JTextField txtMonto;
        JTextField txtReferencia;
        // false mientras el monto sea el sugerido automáticamente (recién tocado el botón, o el
        // carrito cambió y se re-sugirió); true en cuanto el usuario escribe algo distinto a mano.
        // Solo se re-sugiere un monto mientras siga en false: una vez que el usuario lo tocó,
        // es suyo y el sistema no lo vuelve a pisar.
        boolean editadoManualmente = false;
    }

    // La lista de sugerencias que aparece debajo de un campo mientras se escribe (clientes y productos).
    // Ejemplo: se escribe "coca" → "Coca 500", "Coca 1,5 L"...; clic en una y se elige.
    // Es una ventanita que no se queda con el cursor: se puede seguir escribiendo en el campo. Muestra
    // hasta 8 filas y se cierra con Escape o al salir del campo.
    // T = lo que se sugiere (Cliente o Producto).
    private class Autocomplete<T> {
        private final JWindow win;
        private final DefaultListModel<T> model = new DefaultListModel<>();
        private final JList<T> list = new JList<>(model);
        private final JTextField field;
        private final Function<T, String> render;
        private final Consumer<T> onSelect;

        Autocomplete(JTextField field, Function<T, String> render, Consumer<T> onSelect) {
            this.field = field; this.render = render; this.onSelect = onSelect;
            win = new JWindow(SwingUtilities.getWindowAncestor(PointOfSaleFrame.this));
            win.setFocusableWindowState(false);
            win.setAlwaysOnTop(true);
            list.setCellRenderer(new DefaultListCellRenderer() {
                @Override @SuppressWarnings("unchecked")
                public Component getListCellRendererComponent(JList<?> lista, Object value, int idx, boolean sel, boolean foc) {
                    Component componente = super.getListCellRendererComponent(lista, value, idx, sel, foc);
                    if (value != null) setText(render.apply((T) value));
                    return componente;
                }
            });
            list.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i >= 0) { T item = model.get(i); ocultar(); onSelect.accept(item); }
                }
            });
            win.add(new JScrollPane(list));
            field.addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE) ocultar();
                }
            });
            field.addFocusListener(new FocusAdapter() {
                @Override public void focusLost(FocusEvent e) { ocultar(); }
            });
        }

        // Muestra la lista con los elementos dados, ubicada bajo el campo; si no hay elementos, la oculta.
        void mostrar(List<T> items) {
            if (items == null || items.isEmpty() || !field.isShowing()) { ocultar(); return; }
            model.clear();
            for (T item : items) model.addElement(item);
            list.setSelectedIndex(0);
            try {
                Point loc = field.getLocationOnScreen();
                int filas = Math.min(items.size(), 8);
                win.setSize(Math.max(field.getWidth(), 200), filas * 22 + 6);
                win.setLocation(loc.x, loc.y + field.getHeight());
                win.setVisible(true);
            } catch (IllegalComponentStateException ex) {
                ocultar();
            }
        }

        // Oculta la lista de sugerencias.
        void ocultar() { if (win != null) win.setVisible(false); }
    }
}
