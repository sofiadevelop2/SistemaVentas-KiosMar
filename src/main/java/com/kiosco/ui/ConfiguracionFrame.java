package com.kiosco.ui;

import com.kiosco.constants.SinPermisoException;
import com.kiosco.model.Usuario;
import com.kiosco.service.BackupService;
import com.kiosco.service.ConfiguracionService;
import com.kiosco.ui.soporte.Accesibilidad;
import com.kiosco.ui.soporte.Avisos;
import com.kiosco.ui.soporte.Theme;
import com.kiosco.ui.soporte.UiErrores;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JInternalFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Ventana interna (JInternalFrame: una ventana hija dentro de la ventana
 * principal) donde se
 * ajusta el comportamiento general del sistema, sin tocar el código.
 * - Qué ve el usuario: un formulario con secciones (datos del local, datos de
 * transferencia,
 * fiado, stock, ventas, seguridad, ticket/login y respaldo de la base) y un
 * botón Guardar.
 * - Qué guarda: cada opción es un par clave/valor (por ejemplo "cbu"
 * y su número) que
 * ConfiguracionService lee y escribe en la tabla de configuración de la
 * base.
 * CBU es la Clave Bancaria Uniforme, el número de 22 dígitos que identifica una
 * cuenta
 * bancaria en Argentina; el alias es el nombre corto equivalente.
 * - Respaldos: BackupService genera la copia de la base (backup) con
 * mysqldump.
 * - Permiso: todo guardado y todo respaldo exigen
 * CONFIGURACION_SISTEMA. La
 * validación vive en los services, no en esta pantalla: si falta el permiso
 * lanzan
 * SinPermisoException y la pantalla solo muestra el aviso.
 * - Los números se validan antes de escribir nada (ver
 * leerEntero).
 *
 * Mapa del archivo, en el orden en que aparece:
 * - ConfiguracionFrame: Arma la ventana y la llena con los valores guardados.
 * LÓGICA (lo que hace la pantalla):
 * - elegirLogo: Abre el selector de archivos limitado a imágenes y deja la ruta elegida en el
 *   campo del logo (todavía no se copia ni se guarda).
 * - elegirCarpetaBackup: Abre el selector de carpetas (parte de la carpeta ya escrita, si hay) y
 *   deja la elegida en el campo de destino del respaldo.
 * - respaldarAhora: Genera un respaldo inmediato de la base en la carpeta elegida.
 * - generarScriptProgramado: Genera en la carpeta elegida el script .bat de respaldo diario y su
 *   archivo de credenciales, y explica al usuario cómo registrarlo en el Programador de Tareas de
 *   Windows.
 * - cargar: Llena cada campo con el valor guardado.
 * - leerEntero: Lee un campo numérico, o devuelve null habiendo avisado ya al usuario.
 * - guardar: Valida y guarda todas las opciones del formulario.
 * - guardarLogoLocal: Valida el logo elegido (archivo existente, PNG/JPG/JPEG/GIF e imagen
 *   legible) y lo copia a la carpeta de configuración de la aplicación como "logo.ext".
 * - extension: Devuelve la extensión en minúsculas, sin el punto, o cadena vacía si el nombre no
 *   tiene (o termina en punto).
 * DISEÑO (cómo se ve):
 * - construirPantalla: Construye el formulario: una columna de etiquetas y otra de campos,
 *   agrupados por secciones, más la botonera de respaldo y el botón Guardar.
 * - agregarDatosGenerales: Local, transferencia, fiado, stock, ventas, seguridad y pie del ticket.
 * - agregarLogo: Logo del login: la ruta del archivo y un botón para elegirlo en disco.
 * - agregarRespaldo: Respaldo: carpeta de destino y dos acciones (respaldar ahora / generar script
 *   diario).
 * - armarBotonGuardar: El botón Guardar, abajo a la derecha.
 * - seccion: Agrega un título de sección (texto en negrita ocupando las dos columnas).
 * - campo: Agrega una fila "etiqueta + campo de texto" en la fila y.
 */
public class ConfiguracionFrame extends JInternalFrame {

    /**
     * Carpeta de datos locales de la aplicación en el perfil del usuario (guarda el
     * logo y los backups por defecto).
     */
    private static final Path APP_CONFIG_DIR = Path.of(System.getProperty("user.home"), ".kiosco-sistema");

    /**
     * Lee y escribe las opciones (clave/valor) en la base; es quien controla el
     * permiso al guardar.
     */
    private final ConfiguracionService cfg;
    /** Genera los respaldos de la base y el script de respaldo diario. */
    private final BackupService backupService;
    /**
     * Usuario con la sesión abierta; se pasa a los services para que verifiquen su
     * permiso y dejen constancia de quién cambió cada opción.
     */
    private final Usuario usuarioActual;

    // Un campo de texto por opción; se llenan en cargar() y se leen en guardar().
    private JTextField txtNombre, txtDireccion, txtTelefono;
    private JTextField txtCbu, txtAlias, txtBanco;
    private JTextField txtPie, txtLogo;
    /**
     * Días que tiene un cliente para pagar una deuda de fiado antes de considerarla
     * vencida.
     */
    private JTextField txtPlazoFiado;
    /** Porcentaje del stock mínimo a partir del cual se avisa "stock bajo". */
    private JTextField txtStockPorcentaje;
    /** Tope de descuento (% de la venta) para quienes no son administrador. */
    private JTextField txtDescuentoMaximo;
    /** Minutos sin actividad tras los cuales se bloquea la pantalla (0 = nunca). */
    private JTextField txtBloqueoMinutos;
    private JTextField txtCarpetaBackup;

    /**
     * Arma la ventana y la llena con los valores guardados.
     *
     * @param usuarioActual usuario logueado; los services usan su permiso para
     * aceptar o rechazar los cambios
     */
    public ConfiguracionFrame(Usuario usuarioActual) {
        super("Configuración del Sistema", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.cfg = new ConfiguracionService();
        this.backupService = new BackupService();
        construirPantalla();
        cargar();
        // pack() ajusta la ventana al alto real del formulario (incluida la sección de
        // Respaldo); un tamaño fijo cortaría el contenido.
        pack();
        setMinimumSize(new Dimension(640, 560));
    }

    // ═══════════════ LÓGICA: lo que hace la pantalla ═══════════════

    /**
     * Abre el selector de archivos limitado a imágenes y deja la ruta elegida en el
     * campo del logo (todavía no se copia ni se guarda).
     */
    private void elegirLogo() {
        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("Elegir imagen de logo");
        selector.setFileFilter(new FileNameExtensionFilter("Imágenes (png, jpg, jpeg, gif)", "png", "jpg", "jpeg", "gif"));
        if (selector.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            txtLogo.setText(selector.getSelectedFile().getAbsolutePath());
        }
    }

    /**
     * Abre el selector de carpetas (parte de la carpeta ya escrita, si hay) y deja
     * la elegida en el campo de destino del respaldo.
     */
    private void elegirCarpetaBackup() {
        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("Elegir carpeta para los backups");
        selector.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (!txtCarpetaBackup.getText().isBlank()) {
            selector.setCurrentDirectory(new File(txtCarpetaBackup.getText()));
        }
        if (selector.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            txtCarpetaBackup.setText(selector.getSelectedFile().getAbsolutePath());
        }
    }

    /**
     * Genera un respaldo inmediato de la base en la carpeta elegida.
     * - Si no hay carpeta escrita, avisa y no hace nada.
     * - mysqldump (herramienta de MySQL que vuelca la base a un archivo) puede
     * tardar unos
     * segundos incluso en una base chica, por lo que se ejecuta en un hilo aparte
     * para no
     * congelar la ventana (el EDT, el hilo de eventos de Swing, que dibuja y
     * atiende los
     * clics); mientras tanto se muestra el cursor de espera.
     * - Swing solo se puede tocar desde el EDT, así que el resultado se informa
     * volviendo a
     * él con invokeLater: éxito (ruta del archivo), BackupException
     * (mensaje del service) o SinPermisoException (falta
     * CONFIGURACION_SISTEMA).
     * - En los tres casos se restaura el cursor normal.
     */
    private void respaldarAhora() {
        String carpetaTexto = txtCarpetaBackup.getText().trim();
        if (carpetaTexto.isEmpty()) {
            Avisos.advertencia(this, "Elegí primero una carpeta de destino.");
            return;
        }
        File carpeta = new File(carpetaTexto);

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new Thread(() -> {
            try {
                File resultado = backupService.ejecutarBackup(carpeta, usuarioActual);
                SwingUtilities.invokeLater(() -> {
                    setCursor(Cursor.getDefaultCursor());
                    Avisos.info(this, "Backup creado:\n" + resultado.getAbsolutePath());
                });
            } catch (BackupService.BackupException ex) {
                SwingUtilities.invokeLater(() -> {
                    setCursor(Cursor.getDefaultCursor());
                    Avisos.error(this, ex.getMessage());
                });
            } catch (SinPermisoException ex) {
                SwingUtilities.invokeLater(() -> {
                    setCursor(Cursor.getDefaultCursor());
                    UiErrores.sinPermiso(this, ex);
                });
            }
        }, "backup-manual").start();
    }

    /**
     * Genera en la carpeta elegida el script .bat de respaldo diario y su
     * archivo de
     * credenciales, y explica al usuario cómo registrarlo en el Programador de
     * Tareas de Windows.
     * Un botón manual depende de que alguien se acuerde de apretarlo; la tarea
     * programada
     * hace el respaldo sola. La ruta de mysqldump sale de la configuración (por
     * defecto,
     * simplemente "mysqldump"). Los errores del service se muestran como
     * aviso; no se
     * escribe nada en la base.
     */
    private void generarScriptProgramado() {
        String carpetaTexto = txtCarpetaBackup.getText().trim();
        if (carpetaTexto.isEmpty()) {
            Avisos.advertencia(this, "Elegí primero una carpeta de destino.");
            return;
        }
        try {
            String rutaMysqldump = cfg.getString(BackupService.CLAVE_RUTA_MYSQLDUMP, "mysqldump");
            File script = backupService.generarScriptTareaProgramada(
                    new File(carpetaTexto), rutaMysqldump, usuarioActual);
            Avisos.info(this, "Script generado en:\n" + script.getAbsolutePath() +
                    "\n\nJunto a él se generó \"backup_credenciales.cnf\", con los datos de acceso " +
                    "a la base. El script lo necesita al lado para funcionar — no lo borres ni lo " +
                    "muevas a otro lado por separado del .bat.\n\n" +
                    "Para que corra solo todos los días, hay que registrarlo UNA vez en el " +
                    "Programador de Tareas de Windows:\n" +
                    "1. Abrir \"Programador de tareas\" (buscarlo en el menú de Windows).\n" +
                    "2. \"Crear tarea básica\" → elegir que se repita \"Diariamente\", a la hora que prefieras.\n" +
                    "3. En \"Acción\", elegir \"Iniciar un programa\" y seleccionar este archivo .bat.\n" +
                    "4. Guardar. De ahí en adelante, el backup se hace solo, sin que nadie tenga que acordarse.");
        } catch (BackupService.BackupException ex) {
            Avisos.error(this, ex.getMessage());
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        }
    }

    /**
     * Llena cada campo con el valor guardado. Si una opción nunca se guardó (o está
     * vacía)
     * se muestra su valor por defecto: el nombre del local "KIOSCO", los defaults
     * numéricos
     * de ConfiguracionService y, para el respaldo, la carpeta
     * backups
     * dentro de la carpeta de datos locales de la aplicación.
     */
    private void cargar() {
        txtNombre.setText(cfg.getString("nombre_negocio", "KIOSCO"));
        txtDireccion.setText(cfg.getString("direccion", ""));
        txtTelefono.setText(cfg.getString("telefono", ""));
        txtCbu.setText(cfg.getString("cbu", ""));
        txtAlias.setText(cfg.getString("alias", ""));
        txtBanco.setText(cfg.getString("banco_transferencia", ""));
        txtPie.setText(cfg.getString("ticket_pie", ""));
        txtLogo.setText(cfg.getString("logo_path", ""));
        txtPlazoFiado.setText(String.valueOf(cfg.getInt(
                ConfiguracionService.DIAS_PLAZO_FIADO,
                ConfiguracionService.DIAS_PLAZO_FIADO_DEFAULT)));
        txtStockPorcentaje.setText(String.valueOf(cfg.getInt(
                ConfiguracionService.STOCK_BAJO_PORCENTAJE,
                ConfiguracionService.STOCK_BAJO_PORCENTAJE_DEFAULT)));
        txtDescuentoMaximo.setText(String.valueOf(cfg.getInt(
                ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE,
                ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE_DEFAULT)));
        txtBloqueoMinutos.setText(String.valueOf(cfg.getInt(
                ConfiguracionService.BLOQUEO_INACTIVIDAD_MINUTOS,
                ConfiguracionService.BLOQUEO_INACTIVIDAD_MINUTOS_DEFAULT)));
        txtCarpetaBackup.setText(cfg.getString(BackupService.CLAVE_CARPETA_BACKUP,
                APP_CONFIG_DIR.resolve("backups").toString()));
    }

    /**
     * Lee un campo numérico, o devuelve null habiendo avisado ya al usuario.
     *
     * Se valida ANTES de escribir nada: getInt() usa el valor por defecto
     * cuando
     * lo guardado no es un número, así que un texto inválido se aplicaría en
     * silencio
     * como el valor por defecto sin que el usuario lo note.
     */
    private Integer leerEntero(JTextField campo, String queEs, int minimo) {
        int valor;
        try {
            valor = Integer.parseInt(campo.getText().trim());
        } catch (NumberFormatException ex) {
            Avisos.advertencia(this, queEs + " tiene que ser un número entero.");
            campo.requestFocus();
            return null;
        }
        if (valor < minimo) {
            Avisos.advertencia(this, queEs + " no puede ser menor que " + minimo + ".");
            campo.requestFocus();
            return null;
        }
        return valor;
    }

    /**
     * Valida y guarda todas las opciones del formulario.
     * - 1) Valida los cuatro campos numéricos: plazo de fiado (mínimo 0),
     * porcentaje de aviso
     * de stock (mínimo 1), descuento máximo (0 a 100) y minutos de bloqueo (mínimo
     * 0).
     * Ante el primer error avisa, devuelve el foco al campo y corta sin escribir
     * nada.
     * - 2) Valida y copia el logo (ver guardarLogoLocal); puede fallar
     * por archivo inválido.
     * - 3) Escribe cada opción con cfg.set(...), una por una. Cada
     * llamada vuelve a
     * verificar el permiso CONFIGURACION_SISTEMA en el service y deja
     * constancia del usuario.
     * Los errores se muestran con UiErrores: sin permiso, de base de datos
     * o de logo. No hay
     * una transacción única para todas las claves, por eso la validación previa
     * evita llegar a
     * escribir con datos inválidos.
     */
    private void guardar() {
        try {
            // 1) Validar los números antes de escribir nada.
            Integer plazoFiado = leerEntero(txtPlazoFiado, "El plazo para pagar el fiado (días)", 0);
            if (plazoFiado == null)
                return;

            // Mínimo 1: con 0 el umbral sería 0 y "bajo mínimo" no avisaría nunca,
            // lo que desactivaría la alerta de stock sin que sea una decisión explícita.
            Integer stockPorcentaje = leerEntero(txtStockPorcentaje, "El porcentaje de aviso de stock", 1);
            if (stockPorcentaje == null)
                return;

            Integer descuentoMaximo = leerEntero(txtDescuentoMaximo, "El descuento máximo", 0);
            if (descuentoMaximo == null)
                return;
            Integer bloqueoMinutos = leerEntero(txtBloqueoMinutos, "Los minutos de bloqueo por inactividad", 0);
            if (bloqueoMinutos == null)
                return;
            if (descuentoMaximo > 100) {
                Avisos.advertencia(this, "El descuento máximo no puede superar 100 %.");
                txtDescuentoMaximo.requestFocus();
                return;
            }

            // 2) Validar el logo y copiarlo a la carpeta de la aplicación.
            String logoPath = guardarLogoLocal(txtLogo.getText().trim());

            // 3) Guardar cada opción (el service exige el permiso en cada llamada).
            cfg.set("nombre_negocio", txtNombre.getText().trim(), "Nombre del local", usuarioActual);
            cfg.set("direccion", txtDireccion.getText().trim(), "Dirección del local", usuarioActual);
            cfg.set("telefono", txtTelefono.getText().trim(), "Teléfono del local", usuarioActual);
            cfg.set("cbu", txtCbu.getText().trim(), "CBU para transferencias", usuarioActual);
            cfg.set("alias", txtAlias.getText().trim(), "Alias para transferencias", usuarioActual);
            cfg.set("banco_transferencia", txtBanco.getText().trim(), "Banco para transferencias", usuarioActual);
            cfg.set("ticket_pie", txtPie.getText().trim(), "Pie del ticket", usuarioActual);
            cfg.set("logo_path", logoPath, "Ruta del logo en el login", usuarioActual);
            cfg.set(ConfiguracionService.DIAS_PLAZO_FIADO, String.valueOf(plazoFiado),
                    "Días para considerar vencida una deuda de fiado", usuarioActual);
            cfg.set(ConfiguracionService.STOCK_BAJO_PORCENTAJE, String.valueOf(stockPorcentaje),
                    "Porcentaje del stock minimo para avisar stock bajo (100=stock_minimo)", usuarioActual);
            cfg.set(ConfiguracionService.DESCUENTO_MAXIMO_PORCENTAJE, String.valueOf(descuentoMaximo),
                    "Descuento maximo (% de la venta) para usuarios que no son administrador; 100 = sin tope",
                    usuarioActual);
            cfg.set(ConfiguracionService.BLOQUEO_INACTIVIDAD_MINUTOS, String.valueOf(bloqueoMinutos),
                    "Minutos sin usar el sistema antes de bloquear la pantalla; 0 = nunca", usuarioActual);
            cfg.set(BackupService.CLAVE_CARPETA_BACKUP, txtCarpetaBackup.getText().trim(),
                    "Carpeta donde se guardan los backups de la base", usuarioActual);
            // Muestra la ruta definitiva del logo (la copia), no la que se eligió en disco.
            txtLogo.setText(logoPath);

            // El nombre y el logo se ven enseguida en la ventana principal (sin cerrar sesión).
            Window ventana = SwingUtilities.getWindowAncestor(this);
            if (ventana instanceof MainWindow) {
                ((MainWindow) ventana).refrescarNombreYLogo();
            }

            Avisos.info(this, "Configuración guardada.");
        } catch (SinPermisoException ex) {
            UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            UiErrores.operacion(this, "guardar la configuracion", ex);
        } catch (IOException | IllegalArgumentException ex) {
            UiErrores.operacion(this, "guardar el logo", ex);
        }
    }

    /**
     * Valida el logo elegido (archivo existente, PNG/JPG/JPEG/GIF e imagen legible)
     * y lo copia a
     * la carpeta de configuración de la aplicación como "logo.ext".
     *
     * Se copia a una carpeta propia de la aplicación para que el login siga
     * mostrando el logo
     * aunque el archivo original se mueva o se borre. Como el nombre destino es
     * siempre
     * logo.<extensión>, un logo nuevo con la misma extensión reemplaza al
     * anterior.
     * Si el archivo elegido ya es el de destino, no se vuelve a copiar.
     *
     * @return ruta del logo copiado, o cadena vacía si no se eligió ninguno
     * @throws IOException si el archivo no existe, no es una imagen
     * legible o falla la copia
     * @throws IllegalArgumentException si la extensión no es png, jpg, jpeg o gif
     */
    private String guardarLogoLocal(String logoPath) throws IOException {
        if (logoPath == null || logoPath.isBlank()) {
            return "";
        }

        Path origen = Path.of(logoPath).toAbsolutePath().normalize();
        if (!Files.isRegularFile(origen)) {
            throw new IOException("No se encontró el archivo seleccionado.");
        }

        String extension = extension(origen.getFileName().toString());
        if (!extension.matches("png|jpg|jpeg|gif")) {
            throw new IllegalArgumentException("El logo debe ser PNG, JPG, JPEG o GIF.");
        }

        BufferedImage img = ImageIO.read(origen.toFile());
        if (img == null) {
            throw new IOException("El archivo seleccionado no es una imagen válida.");
        }

        Files.createDirectories(APP_CONFIG_DIR);
        Path destino = APP_CONFIG_DIR.resolve("logo." + extension).toAbsolutePath().normalize();
        if (!origen.equals(destino)) {
            Files.copy(origen, destino, StandardCopyOption.REPLACE_EXISTING);
        }
        return destino.toString();
    }

    /**
     * Devuelve la extensión en minúsculas, sin el punto, o cadena vacía si el
     * nombre no tiene (o termina en punto).
     */
    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    /**
     * Construye el formulario: una columna de etiquetas y otra de campos, agrupados
     * por secciones,
     * más la botonera de respaldo y el botón Guardar. Solo arma componentes; los
     * valores
     * se cargan después en cargar().
     */
    private void construirPantalla() {
        setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        int y = 0;
        y = agregarDatosGenerales(form, g, y);
        y = agregarLogo(form, g, y);
        agregarRespaldo(form, g, y);

        JScrollPane scrollForm = new JScrollPane(form,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollForm.setBorder(null);
        scrollForm.getVerticalScrollBar().setUnitIncrement(16);
        add(scrollForm, BorderLayout.CENTER);

        add(armarBotonGuardar(), BorderLayout.SOUTH);
    }

    /** Local, transferencia, fiado, stock, ventas, seguridad y pie del ticket. Devuelve la fila siguiente. */
    private int agregarDatosGenerales(JPanel form, GridBagConstraints g, int y) {
        y = seccion(form, g, y, "DATOS DEL LOCAL");
        txtNombre = campo(form, g, y++, "Nombre del local:");
        txtDireccion = campo(form, g, y++, "Dirección:");
        txtTelefono = campo(form, g, y++, "Teléfono:");

        y = seccion(form, g, y, "TRANSFERENCIA (datos que ve el cliente al pagar)");
        txtCbu = campo(form, g, y++, "CBU:");
        txtAlias = campo(form, g, y++, "Alias:");
        txtBanco = campo(form, g, y++, "Banco:");

        y = seccion(form, g, y, "FIADO");
        txtPlazoFiado = campo(form, g, y++, "Plazo para pagar (días):");

        y = seccion(form, g, y, "STOCK");
        txtStockPorcentaje = campo(form, g, y++, "Avisar al llegar al (% del mínimo):");

        y = seccion(form, g, y, "VENTAS");
        txtDescuentoMaximo = campo(form, g, y++, "Descuento máximo (% de la venta):");
        txtDescuentoMaximo.setToolTipText("Tope para todos los usuarios que no son administrador. 100 = sin tope.");

        y = seccion(form, g, y, "SEGURIDAD");
        txtBloqueoMinutos = campo(form, g, y++, "Bloquear pantalla tras (minutos sin usar):");
        txtBloqueoMinutos.setToolTipText("0 = nunca. Rige desde el próximo inicio de sesión.");

        y = seccion(form, g, y, "TICKET / LOGIN");
        txtPie = campo(form, g, y++, "Pie del ticket:");
        return y;
    }

    /** Logo del login: la ruta del archivo y un botón para elegirlo en disco. Devuelve la fila siguiente. */
    private int agregarLogo(JPanel form, GridBagConstraints g, int y) {
        g.gridx = 0;
        g.gridy = y;
        g.weightx = 0;
        form.add(new JLabel("Logo:"), g);
        txtLogo = new JTextField(22);
        JButton btnExaminar = new JButton("Examinar...");
        Accesibilidad.nombreExplicito(btnExaminar, "Examinar logo del login");
        btnExaminar.addActionListener(e -> elegirLogo());
        JPanel pLogo = new JPanel(new BorderLayout(6, 0));
        pLogo.add(txtLogo, BorderLayout.CENTER);
        pLogo.add(btnExaminar, BorderLayout.EAST);
        g.gridx = 1;
        g.gridy = y++;
        g.weightx = 1.0;
        form.add(pLogo, g);
        return y;
    }

    /** Respaldo: carpeta de destino y dos acciones (respaldar ahora / generar script diario). Devuelve la fila siguiente. */
    private int agregarRespaldo(JPanel form, GridBagConstraints g, int y) {
        y = seccion(form, g, y, "RESPALDO DE LA BASE DE DATOS");
        g.gridx = 0;
        g.gridy = y;
        g.weightx = 0;
        form.add(new JLabel("Carpeta de destino:"), g);
        txtCarpetaBackup = new JTextField(22);
        JButton btnElegirCarpeta = new JButton("Examinar...");
        Accesibilidad.nombreExplicito(btnElegirCarpeta, "Examinar carpeta de destino del respaldo");
        btnElegirCarpeta.addActionListener(e -> elegirCarpetaBackup());
        JPanel pCarpeta = new JPanel(new BorderLayout(6, 0));
        pCarpeta.add(txtCarpetaBackup, BorderLayout.CENTER);
        pCarpeta.add(btnElegirCarpeta, BorderLayout.EAST);
        g.gridx = 1;
        g.gridy = y++;
        g.weightx = 1.0;
        form.add(pCarpeta, g);

        g.gridx = 0;
        g.gridy = y;
        g.gridwidth = 2;
        g.fill = GridBagConstraints.NONE;
        g.anchor = GridBagConstraints.WEST;
        JButton btnRespaldarAhora = new JButton("Respaldar Ahora");
        btnRespaldarAhora.addActionListener(e -> respaldarAhora());
        JButton btnGenerarScript = new JButton("Generar Script para Tarea Programada");
        btnGenerarScript.addActionListener(e -> generarScriptProgramado());
        JPanel pBotonesBackup = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        pBotonesBackup.add(btnRespaldarAhora);
        pBotonesBackup.add(btnGenerarScript);
        form.add(pBotonesBackup, g);
        g.gridwidth = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        y++;
        return y;
    }

    /** El botón Guardar, abajo a la derecha. */
    private JPanel armarBotonGuardar() {
        JButton btnGuardar = new JButton("Guardar");
        btnGuardar.addActionListener(e -> guardar());
        JPanel pBot = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pBot.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        pBot.add(btnGuardar);
        return pBot;
    }

    /**
     * Agrega un título de sección (texto en negrita ocupando las dos columnas).
     *
     * @return la próxima fila libre del formulario
     */
    private int seccion(JPanel form, GridBagConstraints g, int y, String titulo) {
        JLabel etiqueta = new JLabel(titulo);
        etiqueta.setFont(Theme.FONT_HEADER);
        etiqueta.setForeground(Theme.TEXT_SECONDARY);
        g.gridx = 0;
        g.gridy = y;
        g.gridwidth = 2;
        g.weightx = 0;
        form.add(etiqueta, g);
        g.gridwidth = 1;
        return y + 1;
    }

    /**
     * Agrega una fila "etiqueta + campo de texto" en la fila y.
     *
     * @return el campo creado, para que quien llama lo guarde en su atributo
     */
    private JTextField campo(JPanel form, GridBagConstraints g, int y, String label) {
        g.gridx = 0;
        g.gridy = y;
        g.weightx = 0;
        form.add(new JLabel(label), g);
        JTextField campo = new JTextField(22);
        g.gridx = 1;
        g.weightx = 1.0;
        form.add(campo, g);
        return campo;
    }
}
