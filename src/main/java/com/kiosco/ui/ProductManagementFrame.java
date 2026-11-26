package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.model.Categoria;
import com.kiosco.model.Producto;
import com.kiosco.model.Usuario;
import com.kiosco.service.ProductoService;
import com.kiosco.service.UsuarioService;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.ListadoAbm;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.util.Formato;

import java.awt.Color;
import java.awt.Component;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// MUESTRA la pantalla de productos: el catálogo, con filtros, alertas y precios.
//
// Ejemplo: "Stock bajo (8)" → muestra solo los 8 que hay que reponer.
// La pantalla la arma ListadoAbm; acá va lo propio:
// - Filtro por categoría y búsqueda por nombre o código.
// - Columnas con su tipo (precio, stock, vencimiento) para ordenar bien, y colores: vencido en
//   rojo, por vencer (7 días) en amarillo, stock bajo en amarillo claro.
// - "Stock bajo (N)" y "Por vencer" se prenden y apagan; "Actualización Masiva" abre PriceUpdateFrame.
// La ficha es ProductoEditFrame. Las reglas las revisa ProductoService.
//
// Mapa del archivo:
// - ProductManagementFrame: Arma la pantalla con el molde ListadoAbm.
// LÓGICA (lo que hace la pantalla):
// - textoNuevo: Texto del botón de alta.
// - entidadConArticulo: Cómo se nombra un registro en la pregunta de baja.
// - entidadPlural: Plural del registro, para los mensajes.
// - aclaracionAlEliminar: Qué implica eliminar, para la pregunta de baja.
// - filtrosExtra: Filtro propio de esta pantalla, después de Buscar: el combo de categorías.
// - limpiarFiltrosExtra: Vuelve los filtros propios a su valor inicial.
// - accionesEnLaFilaDeFiltros: Los botones propios de esta pantalla van arriba, en la fila de
//   filtros.
// - accionesExtra: Botones propios de esta pantalla.
// - buscar: Lo que se lista según lo buscado y los filtros.
// - id: El id del registro.
// - nombre: El nombre que se muestra en los mensajes.
// - estaActivo: Si el registro está activo.
// - nuevo: Botón Nuevo.
// - editar: Botón Editar.
// - desactivar: cambiarEstado aplica la regla "no se desactiva con stock" y lo audita como baja.
// - reactivar: Lo vuelve a activar con el service.
// - eliminar: Lo borra de la base con el service, si las reglas lo permiten.
// - alternarFiltro: Botones "Stock bajo" y "Por vencer".
// - apagarFiltrosRapidos: Apaga los filtros rápidos Stock bajo y Por vencer.
// - actualizarContadorStockBajo: "Stock bajo (N)": cuántos productos activos hay para reponer (no
//   solo los de la pantalla).
// - cargarCategorias: Llena el combo de categorías una sola vez.
// - seleccionadoEnFila: El producto de una fila de la vista (para los renderers).
// DISEÑO (cómo se ve):
// - columnas: Títulos de las columnas de la tabla.
// - columnaEstado: En qué columna está el Estado.
// - claseDeColumna: El tipo real de cada columna, para que ordene bien.
// - fila: Los datos de una fila, como valores (número, fecha); el formato ("$1.200,00",
//   "23/11/2026") lo ponen los renderers de abajo.
// - fondoDeFila: El color de fondo de un producto activo: 1) Vencido: rojo claro.
// - configurarTabla: Ajustes de la tabla.
// - pintarFiltros: Pinta los botones "Stock bajo" y "Por vencer": apagados, en color suave;
//   prendidos, más fuerte.
// - estiloFiltro: Pinta un botón de filtro rápido, encendido o apagado.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JButton: un botón.
// - JComboBox: una lista desplegable para elegir una opción.
// - JTable: una tabla con filas y columnas.
// - modelo de la tabla (TableModel): los datos que la tabla muestra (la tabla solo los dibuja).
// - renderer: la clase que "dibuja" cada celda (formato de plata, colores...).
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - @Override: "esta versión reemplaza a la de la clase madre".
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - BigDecimal: el tipo de número que se usa para la plata (no pierde centavos).
// - List: una lista de cosas, en orden.
// - condición ? A : B: "si se cumple la condición, A; si no, B".
// - throws SQLException: avisa que puede fallar la base (quien lo llama muestra el error).
// - null: "nada" (no hay valor).
// - IllegalStateException: el error "ahora no se puede" (ej. la caja está cerrada). El mensaje se muestra tal cual.
// - log.info / warn / error: anotar algo en el registro del sistema (kiosco.log), no en pantalla.
// - LocalDate: una fecha sin hora. LocalDateTime: fecha con hora.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ProductManagementFrame extends ListadoAbm<Producto> {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProductManagementFrame.class);

    // Índices de columnas visibles (ver columnas()); en la tabla van +1 por el id oculto.
    private static final int VIS_PRECIO = 4, VIS_STOCK = 5, VIS_MIN = 6, VIS_VENC = 7;

    private final ProductoService productoService = new ProductoService();
    private final JComboBox<Categoria> cmbCategoria = new JComboBox<>();
    private JButton btnStockBajo;
    private JButton btnPorVencer;
    // Filtros rápidos: funcionan como interruptor y son excluyentes (activar uno apaga el otro).
    private boolean filtroStockBajo = false;
    private boolean filtroPorVencer = false;
    // Mientras se llena el combo de categorías, sus eventos no recargan la tabla.
    private boolean llenandoCombo = false;

    // Arma la pantalla con el molde ListadoAbm.
    // 1) El molde recibe el título y quién usa la pantalla (para los permisos).
    // 2) construir() arma todo: filtros, botones y tabla, llamando a los métodos de abajo.
    public ProductManagementFrame(Usuario usuarioActual) {
        // 1) Título y usuario.
        super("Gestión de Productos", usuarioActual);
        // 2) Armar la pantalla.
        construir();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    // Texto del botón de alta.
    @Override protected String textoNuevo() { return "Nuevo Producto"; }
    // Cómo se nombra un registro en la pregunta de baja.
    @Override protected String entidadConArticulo() { return "el producto"; }
    // Plural del registro, para los mensajes.
    @Override protected String entidadPlural() { return "productos"; }
    // Qué implica eliminar, para la pregunta de baja.
    @Override protected String aclaracionAlEliminar() { return "Solo se puede eliminar si nunca se vendió ni se compró."; }

    // Filtro propio de esta pantalla, después de Buscar: el combo de categorías.
    // 1) Poner la etiqueta y el combo.
    // 2) Al elegir una categoría, recargar la lista.
    @Override
    protected void filtrosExtra(JPanel filtros) {
        // 1) Etiqueta y combo.
        filtros.add(new JLabel("Categoría:"));
        filtros.add(cmbCategoria);
        // 2) Elegir una categoría filtra; llenar el combo (cargarCategorias) no dispara una recarga.
        cmbCategoria.addActionListener(e -> { if (!llenandoCombo && isShowing()) recargar(); });
    }

    // Vuelve los filtros propios a su valor inicial.
    // 1) El combo en "Todas".
    // 2) Los filtros rápidos apagados.
    @Override
    protected void limpiarFiltrosExtra() {
        // 1) Combo en "Todas".
        if (cmbCategoria.getItemCount() > 0) cmbCategoria.setSelectedIndex(0);
        // 2) Filtros rápidos apagados.
        apagarFiltrosRapidos();
    }

    // Los botones propios de esta pantalla van arriba, en la fila de filtros.
    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; }

    // Botones propios de esta pantalla.
    // 1) Los filtros rápidos "Stock bajo" y "Por vencer".
    // 2) "Actualización Masiva" de precios: abre PriceUpdateFrame y, si cambió algo, recarga.
    // 3) Ese botón solo aparece si el usuario tiene el permiso PRODUCTOS_PRECIOS (Administrador).
    @Override
    protected void accionesExtra() {
        // 1) Filtros rápidos: se pintan como etiquetas de estado (no como acciones graves).
        btnStockBajo = accionDePantalla("Stock bajo", () -> alternarFiltro(true));
        btnPorVencer = accionDePantalla("Por vencer", () -> alternarFiltro(false));
        pintarFiltros();
        // 2) Actualización masiva de precios.
        JButton btnMasiva = accionDePantalla("Actualización Masiva", () -> {
            PriceUpdateFrame ventana = new PriceUpdateFrame(SwingUtilities.getWindowAncestor(this), usuarioActual);
            ventana.setVisible(true);
            if (ventana.isUpdated()) recargar();
        });
        // 3) El ajuste masivo de precios es solo del Administrador: sin el permiso, no aparece.
        btnMasiva.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.PRODUCTOS_PRECIOS));
    }

    // Lo que se lista según lo buscado y los filtros.
    // 1) Llenar el combo de categorías (la primera vez) y actualizar el contador de "Stock bajo".
    // 2) Si hay un filtro rápido encendido, la lista es la de ese filtro.
    // 3) Si no: los de la categoría elegida (o todos).
    // 4) Quedarse con los que coinciden por nombre o código de barras y con los activos, salvo
    //    que esté tildado "Mostrar Inactivos".
    @Override
    protected List<Producto> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        // 1) Combo y contador.
        cargarCategorias();
        actualizarContadorStockBajo();
        // 2) Filtros rápidos.
        if (filtroStockBajo) return productoService.obtenerBajoStockMinimo();
        if (filtroPorVencer) return productoService.findPorVencer();

        // 3) Por categoría, o todos.
        Categoria cat = (Categoria) cmbCategoria.getSelectedItem();
        List<Producto> lista = (cat != null && cat.getId() != 0)
            ? productoService.findByCategoria(cat.getId()) : productoService.findAll();
        // 4) Por texto y solo activos (salvo que se pidan los inactivos).
        String buscado = texto.toLowerCase();
        return lista.stream()
            .filter(producto -> buscado.isEmpty() || producto.getNombre().toLowerCase().contains(buscado)
                || (producto.getCodigoBarras() != null && producto.getCodigoBarras().toLowerCase().contains(buscado)))
            .filter(producto -> mostrarInactivos || producto.isActivo())
            .collect(Collectors.toList());
    }

    // El id del registro.
    @Override protected Integer id(Producto producto) { return producto.getId(); }
    // El nombre que se muestra en los mensajes.
    @Override protected String nombre(Producto producto) { return producto.getNombre(); }
    // Si el registro está activo.
    @Override protected boolean estaActivo(Producto producto) { return producto.isActivo(); }

    // Botón Nuevo.
    // 1) Abrir el formulario vacío (ProductoEditFrame con null = alta). El formulario guarda
    //    con ProductoService.
    // 2) Avisos del formulario: al guardar, recargar la lista; si creó una categoría nueva,
    //    vaciar el combo para que se vuelva a llenar con ella.
    // 3) Mostrarlo.
    @Override
    protected void nuevo() {
        // 1) Formulario vacío.
        ProductoEditFrame ventana = new ProductoEditFrame(SwingUtilities.getWindowAncestor(this), null, usuarioActual);
        // 2) Qué hacer cuando el formulario avisa algo.
        ventana.setCallback(new ProductoEditFrame.ProductoEditCallback() {
            public void alGuardarProducto(Producto producto) { recargar(); }
            public void alCrearCategoria() {
                llenandoCombo = true;
                cmbCategoria.removeAllItems();   // se vuelve a llenar en la próxima recarga
                llenandoCombo = false;
                recargar();
            }
            public void alCrearProveedor() { }
        });
        // 3) Mostrarlo.
        ventana.setVisible(true);
    }

    // Botón Editar.
    // 1) Volver a leer el producto de la base por su id (la fila de la tabla puede estar vieja).
    // 2) Abrir el formulario con sus datos; el formulario guarda con ProductoService.
    // 3) Al guardar, recargar la lista.
    @Override
    protected void editar(Producto fila) throws SQLException {
        // 1) Releer de la base.
        Producto producto = productoService.findById(fila.getId());
        if (producto == null) throw new IllegalStateException("No se encontró el producto.");
        // 2) Formulario con los datos.
        ProductoEditFrame ventana = new ProductoEditFrame(SwingUtilities.getWindowAncestor(this), producto, usuarioActual);
        // 3) Al guardar, recargar.
        ventana.setCallback(new ProductoEditFrame.ProductoEditCallback() {
            public void alGuardarProducto(Producto guardado) { recargar(); }
            public void alCrearCategoria() { }
            public void alCrearProveedor() { }
        });
        ventana.setVisible(true);
    }

    // cambiarEstado aplica la regla "no se desactiva con stock" y lo audita como baja.
    @Override protected void desactivar(Producto producto) throws SQLException { productoService.cambiarEstado(producto.getId(), false, usuarioActual); }
    // Lo vuelve a activar con el service.
    @Override protected void reactivar(Producto producto) throws SQLException { productoService.cambiarEstado(producto.getId(), true, usuarioActual); }
    // Lo borra de la base con el service, si las reglas lo permiten.
    @Override protected void eliminar(Producto producto) throws SQLException { productoService.delete(producto.getId(), usuarioActual); }

    // ── Filtros rápidos y combo ──────────────────────────────────────────────

    // Botones "Stock bajo" y "Por vencer".
    // 1) Encender el filtro elegido (apagando el otro), o apagarlo si ya estaba encendido.
    // 2) Pintar los botones y recargar la lista.
    // 3) Si no hay nada que mostrar: avisar y volver a apagarlo.
    private void alternarFiltro(boolean stockBajo) {
        // 1) Encender o apagar.
        boolean encender = stockBajo ? !filtroStockBajo : !filtroPorVencer;
        filtroStockBajo = stockBajo && encender;
        filtroPorVencer = !stockBajo && encender;
        // 2) Pintar y recargar.
        pintarFiltros();
        recargar();
        // 3) Si no hay nada que mostrar, se avisa y el filtro no queda encendido sobre una tabla vacía.
        if (encender && tabla.getRowCount() == 0) {
            Avisos.info(this, stockBajo ? "No hay productos con stock bajo." : "No hay productos próximos a vencer.");
            apagarFiltrosRapidos();
            recargar();
        }
    }

    // Apaga los filtros rápidos Stock bajo y Por vencer.
    private void apagarFiltrosRapidos() {
        filtroStockBajo = false;
        filtroPorVencer = false;
        pintarFiltros();
    }

    // "Stock bajo (N)": cuántos productos activos hay para reponer (no solo los de la pantalla).
    private void actualizarContadorStockBajo() {
        try {
            ProductoService.ResumenStock resumen = productoService.resumenStock();
            btnStockBajo.setText(resumen.totalAReponer() == 0 ? "Stock bajo" : "Stock bajo (" + resumen.totalAReponer() + ")");
        } catch (Exception e) {
            log.warn("No se pudo calcular la alerta de stock bajo: {}", e.getMessage(), e);
        }
    }

    // Llena el combo de categorías una sola vez.
    // 1) Si ya está lleno, no hace nada.
    // 2) Poner "Todas" primero y después cada categoría (sin disparar una recarga mientras se llena).
    private void cargarCategorias() throws SQLException {
        // 1) Ya lleno.
        if (cmbCategoria.getItemCount() > 0) return;
        // 2) "Todas" y las categorías.
        llenandoCombo = true;
        try {
            Categoria todas = new Categoria(); todas.setId(0); todas.setNombre("Todas");
            cmbCategoria.addItem(todas);
            for (Categoria categoria : productoService.findAllCategorias()) cmbCategoria.addItem(categoria);
        } finally {
            llenandoCombo = false;
        }
    }

    // El producto de una fila de la vista (para los renderers).
    private Producto seleccionadoEnFila(JTable tabla, int filaVista) {
        return itemDeFila(tabla.convertRowIndexToModel(filaVista));
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Títulos de las columnas de la tabla.
    @Override protected String[] columnas() {
        return new String[]{"Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Mín", "Vencimiento", "Estado"};
    }
    // En qué columna está el Estado.
    @Override protected int columnaEstado() { return 8; }

    // El tipo real de cada columna, para que ordene bien.
    // Ejemplo: Precio como número → $900 antes que $1.200 (como texto, "$1.200" iría antes que "$900").
    @Override protected Class<?> claseDeColumna(int columna) {
        if (columna == VIS_PRECIO) return BigDecimal.class;
        if (columna == VIS_STOCK || columna == VIS_MIN) return Integer.class;
        if (columna == VIS_VENC) return LocalDate.class;
        return Object.class;
    }
    // Los datos de una fila, como valores (número, fecha); el formato ("$1.200,00", "23/11/2026") lo
    // ponen los renderers de abajo.
    // Ejemplo: {"7790895000997", "Coca 500", "Bebidas", "Distribuidora Sur", 1200, 10, 5, 2026-12-31, true}.
    @Override protected Object[] fila(Producto producto) {
        return new Object[]{producto.getCodigoBarras(), producto.getNombre(),
            producto.getNombreCategoria(), producto.getNombreProveedor(),
            producto.getPrecioVenta(), producto.getStockActual(), producto.getStockMinimo(), producto.getFechaVencimiento(), producto.isActivo()};
    }

    // El color de fondo de un producto activo:
    // 1) Vencido: rojo claro.
    // 2) Vence en menos de 7 días: amarillo.
    // 3) Stock en el mínimo o menos: amarillo claro (como el botón "Stock bajo").
    // 4) Si no, blanco.
    // El vencimiento va primero: un producto vencido y con poco stock sale en rojo.
    @Override
    protected Color fondoDeFila(Producto producto) {
        // 1) y 2) Vencimiento; 3) stock; 4) blanco.
        LocalDate venc = producto.getFechaVencimiento();
        if (venc != null && venc.isBefore(LocalDate.now())) return Theme.FILA_VENCIDA;
        if (venc != null && venc.isBefore(LocalDate.now().plusDays(7))) return Theme.FILA_POR_VENCER;
        if (producto.getStockActual() != null && producto.getStockMinimo() != null && producto.getStockActual() <= producto.getStockMinimo())
            return Theme.BADGE_WARNING_BG;
        return Theme.ROW_BACKGROUND;
    }

    // Ajustes de la tabla.
    // 1) El ancho de cada columna (Nombre, la más ancha).
    // 2) Cómo se ve Precio ("$1.200,00"), Stock (en color si falta) y Vencimiento ("31/12/2026").
    // 3) Ordenar sin error cuando un precio o una fecha están vacíos (van primero).
    @Override
    protected void configurarTabla(JTable tabla) {
        // 1) Anchos.
        int[] anchos = {0, 100, 200, 100, 100, 70, 50, 40, 80, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        // 2) Cómo se ven.
        tabla.getColumnModel().getColumn(VIS_PRECIO + 1).setCellRenderer(new MonedaRenderer());
        tabla.getColumnModel().getColumn(VIS_STOCK + 1).setCellRenderer(new StockRenderer());
        tabla.getColumnModel().getColumn(VIS_VENC + 1).setCellRenderer(new FechaRenderer());

        // 3) Ordenar con vacíos.
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(tabla.getModel());
        sorter.setComparator(VIS_PRECIO + 1, Comparator.nullsFirst(Comparator.<BigDecimal>naturalOrder()));
        sorter.setComparator(VIS_VENC + 1, Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()));
        tabla.setRowSorter(sorter);
    }

    // Pinta los botones "Stock bajo" y "Por vencer": apagados, en color suave; prendidos, más fuerte.
    // - Stock bajo: amarillo; prendido, naranja con letra oscura.
    // - Por vencer: rojo claro; prendido, rojo oscuro con letra blanca.
    private void pintarFiltros() {
        // Stock bajo.
        estiloFiltro(btnStockBajo, filtroStockBajo,
            Theme.BADGE_WARNING_BG, Theme.BADGE_WARNING_TEXT, Theme.FILA_STOCK_BAJO, Theme.TEXT_PRIMARY);
        // Por vencer.
        estiloFiltro(btnPorVencer, filtroPorVencer,
            Theme.BADGE_DANGER_BG, Theme.BADGE_DANGER_TEXT, Theme.BADGE_DANGER_TEXT, Theme.TEXTO_SOBRE_OSCURO);
    }

    // Pinta un botón de filtro rápido, encendido o apagado.
    private static void estiloFiltro(JButton boton, boolean encendido,
            Color fondoReposo, Color textoReposo, Color fondoEncendido, Color textoEncendido) {
        boton.setOpaque(true);
        boton.setBorderPainted(false);
        boton.setBackground(encendido ? fondoEncendido : fondoReposo);
        boton.setForeground(encendido ? textoEncendido : textoReposo);
    }

    // ── Renderers de columnas ────────────────────────────────────────────────

    // Precio como "$150,00" a la derecha.
    private static final class MonedaRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean seleccionado, boolean conFoco, int fila, int columna) {
            Component comp = super.getTableCellRendererComponent(tabla, valor, seleccionado, conFoco, fila, columna);
            setHorizontalAlignment(SwingConstants.RIGHT);
            setText(valor instanceof BigDecimal ? Formato.moneda((BigDecimal) valor) : "-");
            return comp;
        }
    }

    // La celda Stock, centrada: rojo si no hay (0 o menos), amarillo si está en el mínimo o menos
    // (solo productos activos). Ejemplo: stock 2 con mínimo 5 → amarillo.
    private final class StockRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean sel, boolean foc, int fila, int columna) {
            Component comp = super.getTableCellRendererComponent(tabla, valor, sel, foc, fila, columna);
            setHorizontalAlignment(SwingConstants.CENTER);
            if (sel) return comp;
            // Primero en blanco: la misma celda se reusa para todas las filas y el color quedaría pegado.
            comp.setBackground(Theme.ROW_BACKGROUND);
            comp.setForeground(Theme.TEXT_PRIMARY);
            Producto producto = seleccionadoEnFila(tabla, fila);
            if (producto != null && producto.isActivo() && producto.getStockActual() != null) {
                if (producto.getStockActual() <= 0) {
                    comp.setBackground(Theme.BADGE_DANGER_BG); comp.setForeground(Theme.BADGE_DANGER_TEXT);
                } else if (producto.getStockMinimo() != null && producto.getStockActual() <= producto.getStockMinimo()) {
                    comp.setBackground(Theme.BADGE_WARNING_BG); comp.setForeground(Theme.BADGE_WARNING_TEXT);
                }
            }
            return comp;
        }
    }

    // Fecha como dd/MM/yyyy ("-" si no tiene).
    private static final class FechaRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        @Override public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean seleccionado, boolean conFoco, int fila, int columna) {
            Component comp = super.getTableCellRendererComponent(tabla, valor, seleccionado, conFoco, fila, columna);
            setText(valor instanceof LocalDate ? ((LocalDate) valor).format(fmt) : "-");
            return comp;
        }
    }
}
