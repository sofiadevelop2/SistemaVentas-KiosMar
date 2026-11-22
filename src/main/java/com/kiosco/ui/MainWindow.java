package com.kiosco.ui;

import com.kiosco.constants.Permisos;
import com.kiosco.model.CajaTurno;
import com.kiosco.model.Usuario;
import com.kiosco.service.CajaService;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.service.UsuarioService;
import com.kiosco.session.SesionActual;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.LogoDelNegocio;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.PropertyVetoException;
import java.sql.SQLException;
import java.util.prefs.Preferences;

import javax.swing.*;
import javax.swing.plaf.basic.BasicInternalFrameUI;

/**
 * Ventana principal de KiosMar (JFrame, la ventana de nivel superior de Swing). Es el "marco" del
 * sistema: una vez que el usuario ingresó por LoginFrame, todo el trabajo diario ocurre acá.
 *
 * Qué ve el usuario: a la izquierda un menú lateral (sidebar) con su nombre y rol arriba, los
 * grupos de pantallas en el medio y "Cerrar Sesión" abajo; a la derecha, el escritorio
 * (JDesktopPane), donde se muestra una sola pantalla interna a la vez (al abrir otra se
 * cierra la anterior y la nueva ocupa todo el espacio).
 *
 * Reglas:
 * - Cada ítem del menú aparece solo si el usuario tiene el permiso de esa pantalla, y un grupo
 *   sin ítems no se muestra. Los atajos de teclado (F1, F2, Ctrl+Shift+L) tienen la misma guarda.
 * - Al abrirse arranca en el Punto de Venta; si la caja está cerrada ofrece abrirla.
 * - Cerrar sesión exige tener la caja cerrada; cerrar la aplicación (la X) no.
 * - Pasado el tiempo configurado sin actividad, se tapa la pantalla pidiendo la contraseña
 *   (BloqueoInactividad).
 *
 * Colabora con CajaService (estado de la caja), UsuarioService (verificar la
 * contraseña en el bloqueo y volver al login) y SesionActual (usuario logueado, que es
 * la fuente de verdad de la sesión). Los permisos se consultan con UsuarioService.tienePermiso.
 *
 * Mapa del archivo, en el orden en que aparece:
 * - MainWindow: Arma la ventana para el usuario que acaba de ingresar: interfaz, menú lateral,
 *   Punto de Venta como primera pantalla y bloqueo por inactividad.
 * LÓGICA (lo que hace la pantalla):
 * - iniciarBloqueoPorInactividad: Activa el bloqueo de pantalla tras N minutos sin usar
 *   (Configuración → SEGURIDAD; 0 = nunca).
 * - volverAlLogin: Cambio de usuario desde la pantalla bloqueada.
 * - mostrarMenuLateral: Muestra u oculta el menú lateral.
 * - menuLateralVisible: true si el menú lateral completo está a la vista.
 * - alternarMenuLateral: Alterna el menú lateral (botón de tres rayas o Ctrl+B).
 * - nombreDelNegocio: Nombre del local guardado en Configuración ("KiosMar" si todavía no se
 *   cargó).
 * - mostrarNombreYLogo: Lee el nombre y el logo de Configuración y los pone en la cabecera del
 *   sidebar.
 * - refrescarNombreYLogo: Vuelve a leer el nombre y el logo del local y actualiza el título de la
 *   ventana y la cabecera del sidebar.
 * - rolLegible: El nombre del rol con mayúscula inicial: "ADMINISTRADOR" → "Administrador".
 * - marcarActivo: Resalta el ítem del sidebar correspondiente a la pantalla que se acaba de abrir.
 * - tienePermiso: Atajo interno para no repetir usuarioActual en cada llamada.
 * - abrir: Abre la pantalla del módulo con su encabezado.
 * - cajaListaParaVender: Si la caja está cerrada, ofrece abrirla (lleva a Control de Caja) y
 *   devuelve false.
 * - abrirCuentasAPagar: Lo usa Movimiento manual de caja para ir a pagarle a un proveedor.
 * - abrirInternalFrame: Muestra una pantalla en el escritorio, reemplazando a la que estaba
 *   abierta.
 * - ajustarFrameAlContenedor: Ubica la pantalla en la esquina del escritorio y la estira al tamaño
 *   completo del escritorio.
 * - ajustarFrameActivoAlContenedor: Reajusta la pantalla abierta al nuevo tamaño del escritorio
 *   (cuando se redimensiona la ventana).
 * - cerrarAplicacion: Cerrar la VENTANA (la X, Alt+F4) no es lo mismo que cerrar sesión.
 * - cerrarSesion: Cierra la sesión del usuario (botón "Cerrar Sesión" o Ctrl+Shift+L) y vuelve al
 *   login.
 * - cerrarFramesHijos: Cierra todas las demás ventanas visibles de la aplicación (diálogos y
 *   ventanas sueltas) salvo esta; se usa antes de cerrar sesión, cambiar de usuario o salir.
 * DISEÑO (cómo se ve):
 * - construirPantalla: Configura la ventana: título con el nombre del usuario, tamaño inicial,
 *   cierre controlado y el escritorio.
 * - construirSidebar: Construye el sidebar de navegación, filtrando cada ítem según los permisos
 *   del usuario: un ítem se agrega solo si el usuario tiene el permiso, y un grupo se agrega solo
 *   si quedó con al menos un ítem.
 * - armarCabecera: Usuario a la izquierda y, a la derecha, el botón que oculta el menú.
 * - armarListaDeModulos: Los grupos del menú con los módulos que el rol puede usar; un grupo sin
 *   ítems no se muestra.
 * - armarTiraMenu: Con el menú oculto queda solo esta tira angosta, con el botón para volver a
 *   mostrarlo.
 * - crearBotonMenu: Botón de tres rayas que alterna el menú.
 * - crearMarcaDelNegocio: Arma la línea con el logo (chico) y el nombre del local que se cargaron
 *   en Configuración.
 * - crearTarjetaUsuario: La tarjeta del menú: el rol arriba y el nombre completo abajo.
 * - crearGrupo: Encabezado de grupo (ej.
 * - crearItem: Un ítem de navegación del sidebar.
 * - lineaSeparadora: Línea fina entre zonas del menú.
 * - crearItemCerrarSesion: Botón "Cerrar Sesión", fijo abajo del todo: siempre visible, no se
 *   desplaza con el resto del menú.
 * - construirAtajosTeclado: Registra F1 / F2 / Ctrl+Shift+L sobre el InputMap/ActionMap del root
 *   pane (el contenedor raíz de la ventana).
 * - configurarComoVistaPrincipal: Hace que una ventana interna se vea como una pantalla completa:
 *   le agrega un encabezado con el nombre del módulo y le quita botones de cerrar, minimizar y
 *   maximizar, borde y barra de título.
 */
public class MainWindow extends JFrame {

    /** Usuario con la sesión iniciada; de él salen el nombre, el rol y los permisos del menú. */
    private final Usuario usuarioActual;
    /** Consulta el estado de la caja (abierta/cerrada) para el Punto de Venta y el cierre de sesión. */
    private final CajaService cajaService;
    /** Se reutiliza para el bloqueo por inactividad y para reabrir el login. */
    private final UsuarioService usuarioService;
    /** Bloqueo de pantalla por inactividad; queda en null si la configuración lo desactiva (0 minutos). */
    private BloqueoInactividad bloqueoInactividad;
    
    /** Escritorio donde se muestran las pantallas internas (una sola a la vez). */
    private JDesktopPane desktopPane;

    /** Ítem del sidebar que corresponde a la pantalla abierta (resaltado); null hasta que se abre una. */
    private JButton botonSidebarActivo;

    /** Preferencias del usuario de Windows (no de la base): sobreviven a cerrar la aplicación. */
    private static final Preferences PREFERENCIAS =
        Preferences.userNodeForPackage(MainWindow.class);
    /** Clave de preferencia: true si el usuario dejó el menú lateral oculto. */
    private static final String PREF_MENU_OCULTO = "menuLateralOculto";

    /** Menú lateral completo y la tira angosta que lo reemplaza cuando está oculto. */
    private JPanel sidebar;
    private JPanel tiraMenu;

    /** Tarjeta con nombre y rol del usuario logueado, arriba del todo del sidebar. */
    /** Logo y nombre del local, arriba de todo del sidebar. Se actualizan con refrescarNombreYLogo(). */
    private JLabel lblMarcaDelNegocio;

    /**
     * Arma la ventana para el usuario que acaba de ingresar: interfaz, menú lateral, Punto de Venta
     * como primera pantalla y bloqueo por inactividad.
     *
     * @param usuario usuario autenticado; si todavía no hay sesión global, se inicia con él
     */
    public MainWindow(Usuario usuario) {
        // Se toma el usuario de SesionActual (fuente de verdad de la sesión); si el login
        // todavía no la había iniciado, se inicia acá con el usuario recibido.
        if (!SesionActual.haySesion()) {
            SesionActual.iniciar(usuario);
        }
        this.usuarioActual = SesionActual.getUsuario();
        this.cajaService = new CajaService();
        this.usuarioService = new UsuarioService();
        
        construirPantalla();
        construirSidebar();

        // Ventas es la primera pantalla: es donde se pasa el turno. Entrar a un
        // escritorio vacío obliga a ir a buscar al menú lo que se debería ver de
        // entrada. Si la caja está cerrada, se ofrece abrirla. Solo si el rol puede vender.
        if (tienePermiso(Modulo.PUNTO_DE_VENTA.getPermiso())) abrir(Modulo.PUNTO_DE_VENTA);
        iniciarBloqueoPorInactividad();
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Activa el bloqueo de pantalla tras N minutos sin usar (Configuración → SEGURIDAD; 0 = nunca).
     * El valor se lee una sola vez al abrir la ventana: un cambio en Configuración rige desde el
     * próximo ingreso. Si el valor es 0 o negativo no se crea ningún bloqueo.
     */
    private void iniciarBloqueoPorInactividad() {
        int minutos = new ConfiguracionService().getInt(
            ConfiguracionService.BLOQUEO_INACTIVIDAD_MINUTOS,
            ConfiguracionService.BLOQUEO_INACTIVIDAD_MINUTOS_DEFAULT);
        if (minutos <= 0) return;
        bloqueoInactividad = new BloqueoInactividad(this, usuarioActual, usuarioService, minutos, this::volverAlLogin);
        bloqueoInactividad.iniciar();
    }

    /**
     * Cambio de usuario desde la pantalla bloqueada. A diferencia de cerrarSesion() no exige cerrar la
     * caja: la caja vive en la base y el siguiente usuario encuentra el mismo turno (ver cerrarAplicacion).
     * Se pierde solo lo que no se guardó, como el carrito de una venta sin cobrar.
     */
    private void volverAlLogin() {
        cerrarFramesHijos();
        usuarioService.registrarCierreSesion(usuarioActual, "Cambio de usuario desde la pantalla bloqueada");
        SesionActual.cerrar();
        dispose();
        SwingUtilities.invokeLater(() -> new LoginFrame(usuarioService).setVisible(true));
    }

    /**
     * Muestra u oculta el menú lateral. Oculto, la pantalla abierta gana su ancho (el
     * escritorio se agranda y ajustarFrameActivoAlContenedor la reacomoda) y queda la tira
     * con el botón para volver a mostrarlo. La elección se recuerda para el próximo ingreso.
     */
    void mostrarMenuLateral(boolean visible) {
        sidebar.setVisible(visible);
        tiraMenu.setVisible(!visible);
        PREFERENCIAS.putBoolean(PREF_MENU_OCULTO, !visible);
        revalidate();
        repaint();
    }

    /** true si el menú lateral completo está a la vista. */
    boolean menuLateralVisible() {
        return sidebar != null && sidebar.isVisible();
    }

    /** Alterna el menú lateral (botón de tres rayas o Ctrl+B). */
    private void alternarMenuLateral() {
        mostrarMenuLateral(!menuLateralVisible());
    }

    /** Nombre del local guardado en Configuración ("KiosMar" si todavía no se cargó). */
    private String nombreDelNegocio() {
        String nombre = new ConfiguracionService().getString("nombre_negocio", "KiosMar");
        return nombre == null || nombre.isBlank() ? "KiosMar" : nombre.trim();
    }

    /** Lee el nombre y el logo de Configuración y los pone en la cabecera del sidebar. */
    private void mostrarNombreYLogo() {
        String nombre = nombreDelNegocio();
        lblMarcaDelNegocio.setText(nombre);
        lblMarcaDelNegocio.setToolTipText(nombre);
        String rutaLogo = new ConfiguracionService().getString("logo_path", "");
        lblMarcaDelNegocio.setIcon(LogoDelNegocio.escalado(rutaLogo, 48, 40));
    }

    /**
     * Vuelve a leer el nombre y el logo del local y actualiza el título de la ventana y la
     * cabecera del sidebar. Lo llama Configuración al guardar, para que el cambio se vea
     * enseguida sin tener que cerrar sesión.
     */
    public void refrescarNombreYLogo() {
        setTitle(nombreDelNegocio() + " - " + usuarioActual.getNombreCompleto());
        mostrarNombreYLogo();
        lblMarcaDelNegocio.revalidate();
        lblMarcaDelNegocio.repaint();
    }

    /** El nombre del rol con mayúscula inicial: "ADMINISTRADOR" → "Administrador". */
    private static String rolLegible(Usuario usuario) {
        String rol = usuario.getRol() != null ? usuario.getRol().getNombre() : "";
        return rol.isEmpty() ? rol : rol.substring(0, 1).toUpperCase() + rol.substring(1).toLowerCase();
    }

    /** Resalta el ítem del sidebar correspondiente a la pantalla que se acaba de abrir. */
    private void marcarActivo(JButton boton) {
        if (botonSidebarActivo != null) {
            botonSidebarActivo.setBackground(Theme.CARD_WHITE);
            botonSidebarActivo.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.CARD_WHITE),
                BorderFactory.createEmptyBorder(6, 13, 6, 8)));
            botonSidebarActivo.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        }
        boton.setBackground(Theme.SELECTION_BACK);
        boton.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.BTN_PRIMARY_BG),
            BorderFactory.createEmptyBorder(6, 13, 6, 8)));
        boton.setFont(new Font("Segoe UI", Font.BOLD, 13));
        botonSidebarActivo = boton;
    }

    /**
     * Atajo interno para no repetir usuarioActual en cada llamada.
     * Delega en UsuarioService (el modelo Usuario es solo datos: no consulta la base).
     *
     * @return true si hay usuario y su rol tiene el permiso indicado
     */
    private boolean tienePermiso(String permiso) {
        return usuarioActual != null && usuarioService.tienePermiso(usuarioActual, permiso);
    }

    /**
     * Abre la pantalla del módulo con su encabezado. El Punto de Venta pide antes la caja
     * abierta: sin turno no hay a qué imputar las ventas.
     */
    private void abrir(Modulo modulo) {
        if (modulo == Modulo.PUNTO_DE_VENTA && !cajaListaParaVender()) return;
        // Si una pantalla falla al armarse (por ejemplo, con un dato inesperado de la base), se avisa
        // y queda en el log. Sin esto el error se perdía y el clic parecía no hacer nada.
        try {
            JInternalFrame pantalla = modulo.crearPantalla(usuarioActual);
            pantalla.putClientProperty("kiosco.modulo", modulo.getEncabezado());
            abrirInternalFrame(pantalla);
        } catch (RuntimeException e) {
            UiErrores.carga(this, "los datos de la pantalla " + modulo.getTitulo(), e);
        }
    }

    /**
     * Si la caja está cerrada, ofrece abrirla (lleva a Control de Caja) y devuelve false. Si
     * no se puede consultar la caja, avisa y deja seguir: el service vuelve a controlarlo al cobrar.
     */
    private boolean cajaListaParaVender() {
        try {
            if (!cajaService.hayCajaAbierta()) {
                int resp = JOptionPane.showConfirmDialog(this, 
                    "La caja está cerrada. ¿Desea abrirla ahora?", 
                    "Caja Cerrada", JOptionPane.YES_NO_OPTION);
                if (resp == JOptionPane.YES_OPTION) abrir(Modulo.CONTROL_DE_CAJA);
                return false;
            }
        } catch (SQLException e) {
            UiErrores.carga(this, "el estado de la caja", e);
        }
        return true;
    }

    /** Lo usa Movimiento manual de caja para ir a pagarle a un proveedor. */
    public void abrirCuentasAPagar() {
        if (!tienePermiso(Permisos.CUENTAS_PAGAR)) {
            Avisos.advertencia(this, "No tiene permiso para usar Cuentas a Pagar. Pida a un administrador que registre el pago.");
            return;
        }
        abrir(Modulo.CUENTAS_A_PAGAR);
    }

    // ── Navegación entre pantallas ───────────────────────────

    /**
     * Muestra una pantalla en el escritorio, reemplazando a la que estaba abierta.
     *
     * Pasos: 1) cerrar las pantallas abiertas (siempre hay una sola); 2) quitarle los botones y
     * la barra de título y agregarle un encabezado con el nombre del módulo; 3) aplicar el tema
     * visual, la tipografía y la accesibilidad (etiquetas asociadas a sus campos); 4) ajustarla al
     * tamaño del escritorio, mostrarla y darle el foco.
     */
    private void abrirInternalFrame(JInternalFrame frame) {
        // Una sola pantalla a la vez: al abrir una nueva se cierra la anterior.
        for (JInternalFrame ventana : desktopPane.getAllFrames()) {
            try {
                ventana.dispose();
            } catch (Exception ignored) {
            }
        }

        configurarComoVistaPrincipal(frame);
        Theme.styleButtonsByText(frame); // tema AMELIA: estila los botones del frame
        Theme.normalizeFonts(frame);     // tipografía uniforme (Segoe UI)
        Accesibilidad.asociarEtiquetas(frame); // etiquetas↔campos, Alt+letra y nombres de tablas
        desktopPane.add(frame);
        ajustarFrameAlContenedor(frame);

        frame.setVisible(true);
        try {
            frame.setSelected(true);
        } catch (PropertyVetoException e) {
        }
    }

    /** Ubica la pantalla en la esquina del escritorio y la estira al tamaño completo del escritorio. */
    private void ajustarFrameAlContenedor(JInternalFrame frame) {
        Dimension size = desktopPane.getSize();
        frame.setLocation(0, 0);
        frame.setSize(size);
    }

    /** Reajusta la pantalla abierta al nuevo tamaño del escritorio (cuando se redimensiona la ventana). */
    private void ajustarFrameActivoAlContenedor() {
        JInternalFrame[] frames = desktopPane.getAllFrames();
        if (frames.length == 0) return;

        // Siempre hay una sola pantalla abierta, por eso alcanza con ajustar la primera.
        ajustarFrameAlContenedor(frames[0]);
    }

    /**
     * Cerrar la VENTANA (la X, Alt+F4) no es lo mismo que cerrar sesión.
     *
     * Cerrar sesión exige tener la caja cerrada (cambio de turno deliberado, con arqueo). Cerrar la
     * aplicación, en cambio, no: la caja vive en la base de datos, no en el proceso de Java, así que
     * para el negocio sigue "abierta" aunque el programa esté cerrado. Al volver a entrar (el mismo
     * usuario u otro) CajaService.getTurnoActivo() busca en toda la tabla, no por usuario, y
     * encuentra el mismo turno; no hace falta reabrirla ni se puede abrir una segunda en paralelo
     * (abrirCaja() falla si ya hay una activa).
     */
    private void cerrarAplicacion() {
        int resp = JOptionPane.showConfirmDialog(this,
            "¿Cerrar KiosMar?",
            "Cerrar aplicación",
            JOptionPane.YES_NO_OPTION);
        if (resp != JOptionPane.YES_OPTION) return;

        cerrarFramesHijos();
        usuarioService.registrarCierreSesion(usuarioActual, "Cerró KiosMar");
        SesionActual.cerrar();
        dispose();
        System.exit(0);
    }

    /**
     * Cierra la sesión del usuario (botón "Cerrar Sesión" o Ctrl+Shift+L) y vuelve al login.
     *
     * Regla de negocio: no se permite si hay un turno de caja abierto, para que el cambio de
     * turno siempre pase por el cierre con arqueo (contar el efectivo y compararlo con lo esperado).
     * Si no se puede consultar el estado de la caja, tampoco se cierra la sesión.
     */
    private void cerrarSesion() {
        // 1) Verificar que no haya caja abierta antes de permitir el logout.
        try {
            CajaTurno turnoAbierto = cajaService.getTurnoActivo();
            if (turnoAbierto != null) {
                Avisos.advertencia(this, "Debe cerrar la caja antes de cerrar sesión.");
                return;
            }
        } catch (Exception e) {
            // Si no se puede confirmar el estado de la caja (p. ej. corte de red en la consulta),
            // NO se cierra sesión: de lo contrario podría salir alguien con la caja abierta sin arquear.
            UiErrores.carga(this, "el estado de la caja", e);
            return;
        }

        // 2) Cerrar todas las ventanas hijas (su windowClosed da de baja los listeners que hayan registrado).
        cerrarFramesHijos();

        // 3) Dejarlo en Logs, borrar la sesión global y volver al login.
        usuarioService.registrarCierreSesion(usuarioActual, "Cerró sesión");
        SesionActual.cerrar();

        dispose();
        SwingUtilities.invokeLater(() -> new LoginFrame(usuarioService).setVisible(true));
    }

    /**
     * Cierra todas las demás ventanas visibles de la aplicación (diálogos y ventanas sueltas) salvo
     * esta; se usa antes de cerrar sesión, cambiar de usuario o salir.
     */
    private void cerrarFramesHijos() {
        // Se recorren todas las ventanas abiertas de la aplicación.
        for (Window window : Window.getWindows()) {
            if (window != this && window.isVisible()) {
                window.dispose(); // dispara windowClosed → desuscribe el listener
            }
        }
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Configura la ventana: título con el nombre del usuario, tamaño inicial, cierre controlado y
     * el escritorio. La X no cierra directamente (DO_NOTHING_ON_CLOSE): pasa por
     * cerrarAplicacion() para pedir confirmación. Al cerrarse la ventana se detiene el
     * temporizador del bloqueo por inactividad.
     */
    private void construirPantalla() {
        setTitle(nombreDelNegocio() + " - " + usuarioActual.getNombreCompleto());
        setSize(1200, 800);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrarAplicacion();
            }
            @Override
            public void windowClosed(WindowEvent e) {
                if (bloqueoInactividad != null) bloqueoInactividad.detener();
            }
        });
        
        // Fondo plano del tema: el escritorio se funde con las pantallas que lo ocupan.
        desktopPane = new JDesktopPane();
        desktopPane.setBackground(Theme.PAGE_BACKGROUND);
        add(desktopPane, BorderLayout.CENTER);

        // Si el usuario redimensiona la ventana, la pantalla abierta se reajusta para seguir ocupando todo el escritorio.
        desktopPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                ajustarFrameActivoAlContenedor();
            }
        });

        // Sin barra de estado inferior: el usuario logueado se muestra arriba
        // del todo del sidebar (ver construirSidebar).
    }

    /**
     * Construye el sidebar de navegación, filtrando cada ítem según los permisos del usuario:
     * un ítem se agrega solo si el usuario tiene el permiso, y un grupo se agrega solo si quedó
     * con al menos un ítem.
     *
     * Los grupos siguen el uso real: "Operación diaria" (Punto de Venta, caja) queda arriba de todo
     * y "Sistema" (administración y auditoría, que un cajero no necesita ver) queda al final, en su
     * propio grupo aparte.
     *
     * Los atajos F1 / F2 / Ctrl+Shift+L se registran sobre el root pane en construirAtajosTeclado(),
     * con la misma guarda de permiso que su botón correspondiente.
     *
     * Los permisos provienen de roles_permisos vía UsuarioService.tienePermiso()
     * (GestorDePermisos, con caché).
     *
     * Ocultar un ítem es solo una comodidad de la interfaz: la seguridad real la aplican los
     * services, que vuelven a verificar el permiso en cada operación.
     */
    private void construirSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(Theme.CARD_WHITE);
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER_LIGHT));
        sidebar.setPreferredSize(new Dimension(250, 0));

        sidebar.add(armarCabecera());
        sidebar.add(lineaSeparadora());
        sidebar.add(Box.createVerticalStrut(8));
        sidebar.add(armarListaDeModulos());   // ocupa el alto libre; "Cerrar Sesión" queda abajo
        sidebar.add(lineaSeparadora());
        sidebar.add(crearItemCerrarSesion());

        tiraMenu = armarTiraMenu();

        this.sidebar = sidebar;
        JPanel izquierda = new JPanel(new BorderLayout());
        izquierda.add(tiraMenu, BorderLayout.WEST);
        izquierda.add(sidebar, BorderLayout.CENTER);
        add(izquierda, BorderLayout.WEST);
        mostrarMenuLateral(!PREFERENCIAS.getBoolean(PREF_MENU_OCULTO, false));
        construirAtajosTeclado();
        revalidate();
    }

    /** Usuario a la izquierda y, a la derecha, el botón que oculta el menú. */
    private JPanel armarCabecera() {
        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setBackground(Theme.CARD_WHITE);
        // Centrada como el separador y la lista de abajo: en un BoxLayout, alineaciones
        // distintas corren los componentes (el nombre quedaría desplazado a la derecha).
        cabecera.setAlignmentX(Component.CENTER_ALIGNMENT);
        cabecera.add(crearMarcaDelNegocio(), BorderLayout.NORTH);
        cabecera.add(crearTarjetaUsuario(), BorderLayout.CENTER);
        JPanel contBotonOcultar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
        contBotonOcultar.setBackground(Theme.CARD_WHITE);
        contBotonOcultar.add(crearBotonMenu("Ocultar menú (Ctrl+B)"));
        cabecera.add(contBotonOcultar, BorderLayout.EAST);
        cabecera.setMaximumSize(new Dimension(Integer.MAX_VALUE, cabecera.getPreferredSize().height));
        return cabecera;
    }

    /** Los grupos del menú con los módulos que el rol puede usar; un grupo sin ítems no se muestra. */
    private JScrollPane armarListaDeModulos() {
        JPanel scrollContent = new JPanel();
        scrollContent.setLayout(new BoxLayout(scrollContent, BoxLayout.Y_AXIS));
        scrollContent.setBackground(Theme.CARD_WHITE);
        scrollContent.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Un grupo se crea con su primer módulo permitido: un grupo sin ítems no aparece.
        java.util.Map<String, JPanel> grupos = new java.util.LinkedHashMap<>();
        for (Modulo modulo : Modulo.values()) {
            if (!tienePermiso(modulo.getPermiso())) continue;
            JPanel grupo = grupos.computeIfAbsent(modulo.getGrupo(), this::crearGrupo);
            grupo.add(crearItem(modulo.getTitulo(), modulo.getAtajo(), () -> abrir(modulo),
                modulo == Modulo.PUNTO_DE_VENTA));
        }
        for (JPanel grupo : grupos.values()) {
            grupo.setAlignmentX(Component.LEFT_ALIGNMENT);
            scrollContent.add(grupo);
        }

        // Un rol sin ningún permiso de pantalla dejaría la barra vacía y parecería una falla:
        // se explica qué pasa y a quién acudir.
        if (scrollContent.getComponentCount() == 0) {
            JLabel sinModulos = new JLabel(
                "<html>Tu rol no tiene módulos habilitados.<br>Pedile a un administrador que revise tus permisos.</html>");
            sinModulos.setForeground(Theme.TEXT_SECONDARY);
            sinModulos.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
            sinModulos.setAlignmentX(Component.LEFT_ALIGNMENT);
            scrollContent.add(sinModulos);
        }

        // Pegado arriba: con pocos módulos la lista conserva su alto natural y no se estira.
        JPanel arriba = new JPanel(new BorderLayout());
        arriba.setBackground(Theme.CARD_WHITE);
        arriba.add(scrollContent, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(arriba);
        scroll.setBorder(null);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.getViewport().setBackground(Theme.CARD_WHITE);
        return scroll;
    }

    /** Con el menú oculto queda solo esta tira angosta, con el botón para volver a mostrarlo. */
    private JPanel armarTiraMenu() {
        JPanel tira = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 12));
        tira.setBackground(Theme.CARD_WHITE);
        tira.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER_LIGHT));
        tira.add(crearBotonMenu("Mostrar menú (Ctrl+B)"));
        return tira;
    }

    /**
     * Botón de tres rayas que alterna el menú. El ícono se dibuja (no es un carácter): así
     * se ve igual en cualquier PC, aunque la fuente no tenga el símbolo ☰.
     */
    private JButton crearBotonMenu(String ayuda) {
        JButton boton = new JButton(new Icon() {
            public int getIconWidth()  { return 16; }
            public int getIconHeight() { return 14; }
            public void paintIcon(Component componente, Graphics g, int x, int y) {
                g.setColor(Theme.TEXT_SECONDARY);
                for (int i = 0; i < 3; i++) g.fillRect(x, y + 1 + i * 5, 16, 2);
            }
        });
        boton.setToolTipText(ayuda);
        boton.getAccessibleContext().setAccessibleName(ayuda);
        boton.setFocusPainted(false);
        boton.setContentAreaFilled(false);
        boton.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        boton.addActionListener(e -> alternarMenuLateral());
        return boton;
    }

    /**
     * Arma la línea con el logo (chico) y el nombre del local que se cargaron en Configuración.
     * Si no hay logo configurado se muestra solo el nombre.
     */
    private JPanel crearMarcaDelNegocio() {
        lblMarcaDelNegocio = new JLabel();
        lblMarcaDelNegocio.setFont(new Font("Segoe UI", Font.BOLD, 15));
        lblMarcaDelNegocio.setForeground(Theme.TEXT_PRIMARY);
        lblMarcaDelNegocio.setIconTextGap(10);
        // Alto fijo (el del logo): así la cabecera no cambia de tamaño si después se carga un logo.
        lblMarcaDelNegocio.setPreferredSize(new Dimension(200, 40));
        mostrarNombreYLogo();

        JPanel marca = new JPanel(new BorderLayout());
        marca.setBackground(Theme.CARD_WHITE);
        marca.setBorder(BorderFactory.createEmptyBorder(14, 16, 0, 16));
        marca.add(lblMarcaDelNegocio, BorderLayout.CENTER);
        return marca;
    }

    /** La tarjeta del menú: el rol arriba y el nombre completo abajo. */
    private JPanel crearTarjetaUsuario() {
        JPanel tarjeta = new JPanel();
        tarjeta.setLayout(new BoxLayout(tarjeta, BoxLayout.Y_AXIS));
        tarjeta.setBackground(Theme.CARD_WHITE);
        tarjeta.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        tarjeta.setAlignmentX(Component.LEFT_ALIGNMENT);

        // Arriba el rol (qué puede hacer) y abajo el nombre completo de quien está usando el
        // sistema. Texto simple (no HTML): si el nombre no entra termina en "..." y el completo
        // aparece al pasar el mouse.
        JLabel lblRol = new JLabel(rolLegible(usuarioActual));
        lblRol.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblRol.setForeground(Theme.TEXT_PRIMARY);
        lblRol.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lblNombre = new JLabel(usuarioActual.getNombreCompleto());
        lblNombre.setToolTipText(usuarioActual.getNombreCompleto() + " (usuario " + usuarioActual.getUsername() + ")");
        lblNombre.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblNombre.setForeground(Theme.TEXT_SECONDARY);
        lblNombre.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblNombre.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        tarjeta.add(lblRol);
        tarjeta.add(lblNombre);
        return tarjeta;
    }

    /** Encabezado de grupo (ej. "OPERACIÓN DIARIA") + panel donde le siguen sus ítems. */
    private JPanel crearGrupo(String titulo) {
        JPanel grupo = new JPanel();
        grupo.setLayout(new BoxLayout(grupo, BoxLayout.Y_AXIS));
        grupo.setBackground(Theme.CARD_WHITE);
        grupo.setAlignmentX(Component.LEFT_ALIGNMENT);
        grupo.setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 0));

        JLabel lblTitulo = new JLabel(titulo.toUpperCase());
        lblTitulo.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblTitulo.setForeground(Theme.TEXT_SECONDARY);
        lblTitulo.setBorder(BorderFactory.createEmptyBorder(0, 16, 6, 16));
        lblTitulo.setAlignmentX(Component.LEFT_ALIGNMENT);
        grupo.add(lblTitulo);
        return grupo;
    }

    /**
     * Un ítem de navegación del sidebar.
     *
     * @param atajo texto del atajo de teclado a mostrar a la derecha (ej. "F1"), o
     * null si no tiene. El registro real de la tecla lo hace
     * construirAtajosTeclado() aparte — esto es solo la etiqueta visual.
     * @param marcarActivoAlInicio si hay que dejarlo resaltado
     * apenas se arma el sidebar (Punto de Venta: es la pantalla
     * con la que arranca la ventana).
     */
    private JButton crearItem(String texto, String atajo, Runnable accion, boolean marcarActivoAlInicio) {
        // El atajo (F1/F2) va DENTRO del mismo HTML del texto del botón, como
        // una celda de tabla a la derecha — nunca como un JLabel hijo agregado
        // con boton.setLayout(new BorderLayout()). Eso último parece razonable
        // pero rompe el cálculo de tamaño de BasicButtonUI/FlatLaf: un JButton
        // espera dibujar su propio ícono+texto, no hacer de contenedor con
        // layout manager propio. Se reproduce con un NullPointerException en
        // BasicButtonUI.getMinimumSize apenas la ventana intenta hacer layout.
        String html = atajo == null
            ? "<html><div style='width:150px'>" + texto + "</div></html>"
            : "<html><table width='190' cellpadding='0' cellspacing='0'><tr>"
                + "<td>" + texto + "</td>"
                + "<td align='right'><font size='2' color='#B8B9C2'>" + atajo + "</font></td>"
                + "</tr></table></html>";
        JButton boton = new JButton(html);
        boton.setHorizontalAlignment(SwingConstants.LEFT);
        boton.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        boton.setForeground(Theme.TEXT_PRIMARY);
        boton.setBackground(Theme.CARD_WHITE);
        boton.setOpaque(true);
        boton.setBorderPainted(false);
        boton.setFocusPainted(false);
        boton.setContentAreaFilled(true);
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        boton.setAlignmentX(Component.LEFT_ALIGNMENT);
        boton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        boton.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.CARD_WHITE),
            BorderFactory.createEmptyBorder(6, 13, 6, 8)));

        boton.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (boton != botonSidebarActivo) boton.setBackground(Theme.COOL_CREAM);
            }
            @Override public void mouseExited(MouseEvent e) {
                if (boton != botonSidebarActivo) boton.setBackground(Theme.CARD_WHITE);
            }
        });

        boton.addActionListener(e -> {
            accion.run();
            marcarActivo(boton);
        });

        if (marcarActivoAlInicio) {
            SwingUtilities.invokeLater(() -> marcarActivo(boton));
        }

        return boton;
    }

    /**
     * Línea fina entre zonas del menú. Alto fijo: en un BoxLayout un JSeparator sin tope se
     * estira y deja huecos cuando el rol tiene pocos módulos.
     */
    private static JSeparator lineaSeparadora() {
        JSeparator linea = new JSeparator();
        linea.setMaximumSize(new Dimension(Integer.MAX_VALUE, linea.getPreferredSize().height));
        return linea;
    }

    /** Botón "Cerrar Sesión", fijo abajo del todo: siempre visible, no se desplaza con el resto del menú. */
    private JPanel crearItemCerrarSesion() {
        JPanel cont = new JPanel(new BorderLayout());
        cont.setBackground(Theme.CARD_WHITE);
        cont.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));

        JButton boton = new JButton("Cerrar Sesión");
        boton.setHorizontalAlignment(SwingConstants.LEFT);
        boton.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        boton.setForeground(Theme.TEXT_SECONDARY);
        boton.setBackground(Theme.CARD_WHITE);
        boton.setOpaque(true);
        boton.setBorderPainted(false);
        boton.setFocusPainted(false);
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        boton.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 8));
        boton.addActionListener(e -> cerrarSesion());
        boton.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { boton.setBackground(Theme.COOL_CREAM); }
            @Override public void mouseExited(MouseEvent e) { boton.setBackground(Theme.CARD_WHITE); }
        });
        cont.add(boton, BorderLayout.CENTER);
        // Alto fijo, como la cabecera: con pocos módulos (un vendedor) el espacio libre lo
        // toma el relleno de arriba y el botón queda abajo, del tamaño normal.
        cont.setMaximumSize(new Dimension(Integer.MAX_VALUE, cont.getPreferredSize().height));
        return cont;
    }

    /**
     * Registra F1 / F2 / Ctrl+Shift+L sobre el InputMap/ActionMap del root pane (el contenedor raíz
     * de la ventana). Cada atajo aplica la misma guarda de permiso que su botón.
     */
    private void construirAtajosTeclado() {
        JRootPane root = getRootPane();
        InputMap teclas = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap acciones = root.getActionMap();

        for (Modulo modulo : Modulo.values()) {
            if (modulo.getAtajo() == null || !tienePermiso(modulo.getPermiso())) continue;
            teclas.put(KeyStroke.getKeyStroke(modulo.getAtajo()), "kiosco." + modulo.name());
            acciones.put("kiosco." + modulo.name(), new AbstractAction() {
                public void actionPerformed(ActionEvent e) { abrir(modulo); }
            });
        }
        teclas.put(KeyStroke.getKeyStroke("ctrl B"), "kiosco.menuLateral");
        acciones.put("kiosco.menuLateral", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { alternarMenuLateral(); }
        });
        teclas.put(KeyStroke.getKeyStroke("ctrl shift L"), "kiosco.cerrarSesion");
        acciones.put("kiosco.cerrarSesion", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { cerrarSesion(); }
        });
    }

    /**
     * Hace que una ventana interna se vea como una pantalla completa: le agrega un encabezado con
     * el nombre del módulo y le quita botones de cerrar, minimizar y maximizar, borde y barra de
     * título. El encabezado se agrega una sola vez (se marca con la propiedad
     * kiosco.headerWrapped). El nombre sale de la propiedad kiosco.modulo de la
     * ventana (la pone abrir(Modulo)) o, si no tiene, de su título.
     */
    private void configurarComoVistaPrincipal(JInternalFrame frame) {
        if (!Boolean.TRUE.equals(frame.getClientProperty("kiosco.headerWrapped"))) {
            Container originalContent = frame.getContentPane();
            JPanel wrapper = new JPanel(new BorderLayout());
            String modulo = (String) frame.getClientProperty("kiosco.modulo");
            String headerText = (modulo != null && !modulo.isBlank())
                ? ("  " + modulo)
                : ("  " + frame.getTitle());
            JLabel header = new JLabel(headerText);
            header.setFont(new Font("Segoe UI", Font.BOLD, 16));
            header.setForeground(Theme.TEXT_PRIMARY);
            header.setBackground(Theme.CARD_WHITE);
            header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER_LIGHT));
            header.setOpaque(true);
            wrapper.add(header, BorderLayout.NORTH);
            wrapper.add(originalContent, BorderLayout.CENTER);
            frame.setContentPane(wrapper);
            frame.putClientProperty("kiosco.headerWrapped", Boolean.TRUE);
        }

        // Quitar min/max/cerrar y la barra de título (para que se vea como pantalla completa dentro del Main)
        frame.setClosable(false);
        frame.setIconifiable(false);
        frame.setMaximizable(false);
        frame.setResizable(false);

        frame.setBorder(null);
        // Intentar quitar la barra de título de forma segura
        try {
            BasicInternalFrameUI decoracion = (BasicInternalFrameUI) frame.getUI();
            if (decoracion != null) {
                decoracion.setNorthPane(null);
            }
        } catch (Exception ex) {
            // Si falla, solo quitamos borde y dejamos sin título
            frame.putClientProperty("JInternalFrame.isPalette", Boolean.TRUE);
        }
    }
}
