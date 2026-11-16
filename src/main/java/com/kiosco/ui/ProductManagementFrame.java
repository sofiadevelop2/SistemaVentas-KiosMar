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


/**
 * ABM del catálogo de productos. La pantalla común la arma {@link ListadoAbm}; acá va lo propio:
 * <ul>
 *   <li>Filtro por categoría, además de buscar por nombre o código de barras.</li>
 *   <li>Columnas con tipo real (precio, stock, vencimiento) para que se ordenen bien, y filas
 *       pintadas por alerta: vencido en rojo, por vencer (7 días) en amarillo y stock bajo en
 *       amarillo claro.</li>
 *   <li>Dos filtros rápidos que funcionan como interruptor ("Stock bajo (N)" y "Por vencer") y
 *       "Actualización Masiva" de precios ({@link PriceUpdateFrame}).</li>
 * </ul>
 * Alta y edición en {@link ProductoEditFrame}. Las reglas (permiso {@code PRODUCTOS_GESTION}, no
 * desactivar con stock, no eliminar con ventas o compras) las aplica {@link ProductoService}.
 */
public class ProductManagementFrame extends ListadoAbm<Producto> {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProductManagementFrame.class);

    // Índices de columnas visibles (ver columnas()); en la tabla van +1 por el id oculto.
    private static final int VIS_PRECIO = 4, VIS_STOCK = 5, VIS_MIN = 6, VIS_VENC = 7;

    private final ProductoService productoService = new ProductoService();
    private final JComboBox<Categoria> cmbCategoria = new JComboBox<>();
    private JButton btnStockBajo;
    private JButton btnPorVencer;
    /** Filtros rápidos: funcionan como interruptor y son excluyentes (activar uno apaga el otro). */
    private boolean filtroStockBajo = false;
    private boolean filtroPorVencer = false;
    /** Mientras se llena el combo de categorías, sus eventos no recargan la tabla. */
    private boolean llenandoCombo = false;

    public ProductManagementFrame(Usuario usuarioActual) {
        super("Gestión de Productos", usuarioActual);
        construir();
    }

    @Override protected String textoNuevo() { return "Nuevo Producto"; }
    @Override protected String entidadConArticulo() { return "el producto"; }
    @Override protected String entidadPlural() { return "productos"; }
    @Override protected String aclaracionAlEliminar() { return "Solo se puede eliminar si nunca se vendió ni se compró."; }

    @Override protected String[] columnas() {
        return new String[]{"Código", "Nombre", "Categoría", "Proveedor", "Precio", "Stock", "Mín", "Vencimiento", "Estado"};
    }
    @Override protected int columnaEstado() { return 8; }

    /** El sorter elige el comparador según este tipo: tiene que ser el tipo REAL de cada valor. */
    @Override protected Class<?> claseDeColumna(int c) {
        if (c == VIS_PRECIO) return BigDecimal.class;
        if (c == VIS_STOCK || c == VIS_MIN) return Integer.class;
        if (c == VIS_VENC) return LocalDate.class;
        return Object.class;
    }

    @Override
    protected void filtrosExtra(JPanel filtros) {
        filtros.add(new JLabel("Categoría:"));
        filtros.add(cmbCategoria);
        // Elegir una categoría filtra; llenar el combo (cargarCategorias) no dispara una recarga.
        cmbCategoria.addActionListener(e -> { if (!llenandoCombo && isShowing()) recargar(); });
    }

    @Override
    protected void limpiarFiltrosExtra() {
        if (cmbCategoria.getItemCount() > 0) cmbCategoria.setSelectedIndex(0);
        apagarFiltrosRapidos();
    }

    @Override
    protected boolean accionesEnLaFilaDeFiltros() { return true; } // sus botones van arriba, en los filtros

    @Override
    protected void accionesExtra() {
        // Filtros rápidos: se pintan como etiquetas de estado (no como acciones graves).
        btnStockBajo = accionDePantalla("Stock bajo", () -> alternarFiltro(true));
        btnPorVencer = accionDePantalla("Por vencer", () -> alternarFiltro(false));
        pintarFiltros();
        JButton btnMasiva = accionDePantalla("Actualización Masiva", () -> {
            PriceUpdateFrame f = new PriceUpdateFrame(SwingUtilities.getWindowAncestor(this), usuarioActual);
            f.setVisible(true);
            if (f.isUpdated()) recargar();
        });
        // El ajuste masivo de precios es solo del Administrador: sin el permiso, no aparece (R2-06).
        btnMasiva.setVisible(new UsuarioService()
            .tienePermiso(usuarioActual, Permisos.PRODUCTOS_PRECIOS));
    }

    @Override
    protected List<Producto> buscar(String texto, boolean mostrarInactivos) throws SQLException {
        cargarCategorias();
        actualizarContadorStockBajo();
        if (filtroStockBajo) return productoService.obtenerBajoStockMinimo();
        if (filtroPorVencer) return productoService.findPorVencer();

        Categoria cat = (Categoria) cmbCategoria.getSelectedItem();
        List<Producto> lista = (cat != null && cat.getId() != 0)
            ? productoService.findByCategoria(cat.getId()) : productoService.findAll();
        String t = texto.toLowerCase();
        return lista.stream()
            .filter(p -> t.isEmpty() || p.getNombre().toLowerCase().contains(t)
                || (p.getCodigoBarras() != null && p.getCodigoBarras().toLowerCase().contains(t)))
            .filter(p -> mostrarInactivos || p.isActivo())
            .collect(Collectors.toList());
    }

    @Override protected Integer id(Producto p) { return p.getId(); }
    @Override protected String nombre(Producto p) { return p.getNombre(); }
    @Override protected boolean estaActivo(Producto p) { return p.isActivo(); }
    /** El modelo guarda VALORES (BigDecimal, LocalDate); el formato lo ponen los renderers. */
    @Override protected Object[] fila(Producto p) {
        return new Object[]{p.getCodigoBarras(), p.getNombre(),
            p.getNombreCategoria(), p.getNombreProveedor(),
            p.getPrecioVenta(), p.getStockActual(), p.getStockMinimo(), p.getFechaVencimiento(), p.isActivo()};
    }

    /**
     * Fila de un producto activo: rojo si venció, amarillo si vence en menos de 7 días, amarillo claro
     * si el stock está en o bajo el mínimo. El vencimiento tiene prioridad sobre el stock.
     */
    @Override
    protected Color fondoDeFila(Producto p) {
        LocalDate venc = p.getFechaVencimiento();
        if (venc != null && venc.isBefore(LocalDate.now())) return Theme.FILA_VENCIDA;
        if (venc != null && venc.isBefore(LocalDate.now().plusDays(7))) return Theme.FILA_POR_VENCER;
        if (p.getStockActual() != null && p.getStockMinimo() != null && p.getStockActual() <= p.getStockMinimo())
            return Theme.BADGE_WARNING_BG; // amarillo claro, igual que el botón "Stock bajo" y la celda
        return Theme.ROW_BACKGROUND;
    }

    @Override
    protected void configurarTabla(JTable tabla) {
        int[] anchos = {0, 100, 200, 100, 100, 70, 50, 40, 80, 80}; // 0 = id oculto
        for (int i = 1; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        tabla.getColumnModel().getColumn(VIS_PRECIO + 1).setCellRenderer(new MonedaRenderer());
        tabla.getColumnModel().getColumn(VIS_STOCK + 1).setCellRenderer(new StockRenderer());
        tabla.getColumnModel().getColumn(VIS_VENC + 1).setCellRenderer(new FechaRenderer());

        // Ordenamiento con nulos (precio o vencimiento vacíos) sin romper el comparador.
        TableRowSorter<TableModel> sorter = new TableRowSorter<>(tabla.getModel());
        sorter.setComparator(VIS_PRECIO + 1, Comparator.nullsFirst(Comparator.<BigDecimal>naturalOrder()));
        sorter.setComparator(VIS_VENC + 1, Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()));
        tabla.setRowSorter(sorter);
    }

    @Override
    protected void nuevo() {
        ProductoEditFrame f = new ProductoEditFrame(SwingUtilities.getWindowAncestor(this), null, usuarioActual);
        f.setCallback(new ProductoEditFrame.ProductoEditCallback() {
            public void alGuardarProducto(Producto p) { recargar(); }
            public void alCrearCategoria() {
                llenandoCombo = true;
                cmbCategoria.removeAllItems();   // se vuelve a llenar en la próxima recarga
                llenandoCombo = false;
                recargar();
            }
            public void alCrearProveedor() { }
        });
        f.setVisible(true);
    }

    @Override
    protected void editar(Producto fila) throws SQLException {
        Producto p = productoService.findById(fila.getId());
        if (p == null) throw new IllegalStateException("No se encontró el producto.");
        ProductoEditFrame f = new ProductoEditFrame(SwingUtilities.getWindowAncestor(this), p, usuarioActual);
        f.setCallback(new ProductoEditFrame.ProductoEditCallback() {
            public void alGuardarProducto(Producto pr) { recargar(); }
            public void alCrearCategoria() { }
            public void alCrearProveedor() { }
        });
        f.setVisible(true);
    }

    /** cambiarEstado aplica la regla "no se desactiva con stock" y lo audita como baja. */
    @Override protected void desactivar(Producto p) throws SQLException { productoService.cambiarEstado(p.getId(), false, usuarioActual); }
    @Override protected void reactivar(Producto p) throws SQLException { productoService.cambiarEstado(p.getId(), true, usuarioActual); }
    @Override protected void eliminar(Producto p) throws SQLException { productoService.delete(p.getId(), usuarioActual); }

    // ── Filtros rápidos y combo ──────────────────────────────────────────────

    /** Enciende el filtro elegido (apagando el otro) o lo apaga si ya estaba encendido. */
    private void alternarFiltro(boolean stockBajo) {
        boolean encender = stockBajo ? !filtroStockBajo : !filtroPorVencer;
        filtroStockBajo = stockBajo && encender;
        filtroPorVencer = !stockBajo && encender;
        pintarFiltros();
        recargar();
        // Si no hay nada que mostrar, se avisa y el filtro no queda encendido sobre una tabla vacía.
        if (encender && tabla.getRowCount() == 0) {
            Avisos.info(this, stockBajo ? "No hay productos con stock bajo." : "No hay productos próximos a vencer.");
            apagarFiltrosRapidos();
            recargar();
        }
    }

    private void apagarFiltrosRapidos() {
        filtroStockBajo = false;
        filtroPorVencer = false;
        pintarFiltros();
    }

    /** En reposo, color de etiqueta; encendido, el mismo tono más oscuro con texto blanco. */
    private void pintarFiltros() {
        // Stock bajo encendido: naranja (el mismo tono que resaltaba las celdas), con letra oscura.
        estiloFiltro(btnStockBajo, filtroStockBajo,
            Theme.BADGE_WARNING_BG, Theme.BADGE_WARNING_TEXT, Theme.FILA_STOCK_BAJO, Theme.TEXT_PRIMARY);
        // Por vencer encendido: el rojo más oscuro con letra blanca, como antes.
        estiloFiltro(btnPorVencer, filtroPorVencer,
            Theme.BADGE_DANGER_BG, Theme.BADGE_DANGER_TEXT, Theme.BADGE_DANGER_TEXT, Theme.TEXTO_SOBRE_OSCURO);
    }

    private static void estiloFiltro(JButton b, boolean encendido,
            Color fondoReposo, Color textoReposo, Color fondoEncendido, Color textoEncendido) {
        b.setOpaque(true);
        b.setBorderPainted(false);
        b.setBackground(encendido ? fondoEncendido : fondoReposo);
        b.setForeground(encendido ? textoEncendido : textoReposo);
    }

    /** "Stock bajo (N)": cuántos productos activos hay para reponer (no solo los de la pantalla). */
    private void actualizarContadorStockBajo() {
        try {
            ProductoService.ResumenStock r = productoService.resumenStock();
            btnStockBajo.setText(r.totalAReponer() == 0 ? "Stock bajo" : "Stock bajo (" + r.totalAReponer() + ")");
        } catch (Exception e) {
            log.warn("No se pudo calcular la alerta de stock bajo: {}", e.getMessage(), e);
        }
    }

    private void cargarCategorias() throws SQLException {
        if (cmbCategoria.getItemCount() > 0) return;
        llenandoCombo = true;
        try {
            Categoria todas = new Categoria(); todas.setId(0); todas.setNombre("Todas");
            cmbCategoria.addItem(todas);
            for (Categoria c : productoService.findAllCategorias()) cmbCategoria.addItem(c);
        } finally {
            llenandoCombo = false;
        }
    }

    // ── Renderers de columnas ────────────────────────────────────────────────

    /** Precio como "$150,00" a la derecha. */
    private static final class MonedaRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setHorizontalAlignment(SwingConstants.RIGHT);
            setText(v instanceof BigDecimal ? Formato.moneda((BigDecimal) v) : "-");
            return comp;
        }
    }

    /** Stock centrado: rojo si no hay, amarillo si está en o bajo el mínimo (solo activos). */
    private final class StockRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, sel, foc, r, c);
            setHorizontalAlignment(SwingConstants.CENTER);
            if (sel) return comp;
            // El renderer se reusa en todas las filas: sin este reset, una alerta quedaría pegada.
            comp.setBackground(Theme.ROW_BACKGROUND);
            comp.setForeground(Theme.TEXT_PRIMARY);
            Producto p = seleccionadoEnFila(t, r);
            if (p != null && p.isActivo() && p.getStockActual() != null) {
                if (p.getStockActual() <= 0) {
                    comp.setBackground(Theme.BADGE_DANGER_BG); comp.setForeground(Theme.BADGE_DANGER_TEXT);
                } else if (p.getStockMinimo() != null && p.getStockActual() <= p.getStockMinimo()) {
                    comp.setBackground(Theme.BADGE_WARNING_BG); comp.setForeground(Theme.BADGE_WARNING_TEXT);
                }
            }
            return comp;
        }
    }

    /** Fecha como dd/MM/yyyy ("-" si no tiene). */
    private static final class FechaRenderer extends DefaultTableCellRenderer {
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean s, boolean f, int r, int c) {
            Component comp = super.getTableCellRendererComponent(t, v, s, f, r, c);
            setText(v instanceof LocalDate ? ((LocalDate) v).format(fmt) : "-");
            return comp;
        }
    }

    /** El producto de una fila de la vista (para los renderers). */
    private Producto seleccionadoEnFila(JTable t, int filaVista) {
        return itemDeFila(t.convertRowIndexToModel(filaVista));
    }
}
