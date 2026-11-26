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

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Configuración del sistema: las opciones que se cambian sin tocar el código, y los backups.
// Ejemplo: cambiar "Plazo del fiado" de 30 a 15 días → Guardar → queda en Logs "dias_plazo_fiado: 30 → 15".
// Secciones: datos del local, datos de transferencia (CBU y alias), fiado, stock, ventas,
// seguridad, ticket y logo, y respaldo de la base.
// Cada opción es un par nombre/valor que guarda ConfiguracionService; los backups los hace
// BackupService con mysqldump. Todo pide el permiso CONFIGURACION_SISTEMA (lo revisan los services).
// CBU = el número de 22 dígitos de una cuenta bancaria; el alias es su nombre corto.
//
// Mapa del archivo:
// - ConfiguracionFrame: Arma la ventana y la llena con lo guardado.
// LÓGICA (lo que hace la pantalla):
// - elegirLogo: Abre la ventana para elegir una imagen y pone su ruta en el campo del logo
//   (todavía no se guarda).
// - elegirCarpetaBackup: Abre la ventana para elegir la carpeta de los backups y la pone en su
//   campo.
// - respaldarAhora: Botón "Respaldar ahora": hace un backup ya, en la carpeta elegida.
// - generarScriptProgramado: Botón para el backup diario: crea en la carpeta el .bat y el archivo
//   de la contraseña, y explica cómo registrarlo en el Programador de Tareas de Windows (así se
//   hace solo, sin depender de que alguien se acuerde).
// - cargar: Llena cada campo con lo guardado.
// - leerEntero: Lee un campo de número; si está mal, avisa y devuelve null.
// - guardar: Botón "Guardar".
// - guardarLogoLocal: Revisa el logo (que exista, sea PNG, JPG, JPEG o GIF y se pueda abrir) y lo
//   copia a la carpeta del programa como "logo.png" (o la extensión que tenga).
// - extension: La extensión en minúscula, sin el punto.
// DISEÑO (cómo se ve):
// - construirPantalla: Arma el formulario de Configuración, por secciones, con etiquetas a la
//   izquierda y campos a la derecha (con barra para bajar si no entra).
// - agregarDatosGenerales: Las secciones generales, cada una con su título: DATOS DEL LOCAL
//   (nombre, dirección, teléfono), TRANSFERENCIA (CBU, alias y banco que se le dictan al cliente),
//   FIADO (plazo para pagar), STOCK (cuándo avisar), VENTAS (descuento máximo), SEGURIDAD (minutos
//   sin usar para bloquear) y TICKET / LOGIN (pie del ticket).
// - agregarLogo: El logo: la ruta del archivo y un botón para elegirlo.
// - agregarRespaldo: RESPALDO DE LA BASE DE DATOS: la carpeta ("Examinar...") y dos botones:
//   "Respaldar Ahora" y "Generar Script para Tarea Programada" (para que Windows haga el respaldo
//   solo, todos los días).
// - armarBotonGuardar: El botón Guardar, abajo a la derecha.
// - seccion: Un título de sección en negrita, a lo ancho.
// - campo: Una fila "Etiqueta: [campo]" y devuelve el campo.
//
// Quién lo usa: se abre desde el menú de la izquierda de MainWindow (la lista de pantallas está en Modulo).
//
// PALABRAS QUE VAS A VER ACÁ
// - JInternalFrame: una pantalla que se abre ADENTRO de la ventana principal.
// - JPanel: un "recuadro" donde se acomodan otras piezas.
// - JLabel: un texto que se muestra (no se puede escribir en él).
// - JTextField / JTextArea: un campo para escribir (una línea / varias).
// - JButton: un botón.
// - JScrollPane: le agrega barra para bajar cuando no entra todo.
// - BorderLayout: acomoda en 5 zonas: NORTH (arriba), SOUTH (abajo), WEST, EAST y CENTER.
// - GridBagLayout: acomoda en una grilla de filas y columnas (gridx = columna, gridy = fila).
// - FlowLayout / BoxLayout: acomoda uno al lado del otro / uno debajo del otro.
// - addActionListener(e -> ...): qué hacer cuando se aprieta (el botón, Enter...).
// - SwingUtilities.invokeLater: hacerlo "en un ratito", cuando la pantalla esté libre.
// - Theme: los colores, letras y estilos de todo el sistema (en ui/soporte).
// - UiErrores / Avisos: mostrar errores y avisos siempre igual (en ui/soporte).
// - null: "nada" (no hay valor).
// - SinPermisoException: el error "no tenés permiso" (la pantalla lo muestra como aviso).
// - IllegalArgumentException: el error "dato mal cargado" (ej. precio negativo). El mensaje se muestra tal cual.
// - static final: un valor fijo, que no cambia nunca (una "constante").
// ═══════════════════════════════════════════════════════════════════════════════
public class ConfiguracionFrame extends JInternalFrame {

    // La carpeta del programa en la PC: ~/.kiosco-sistema (ahí quedan el logo y los backups por defecto).
    private static final Path APP_CONFIG_DIR = Path.of(System.getProperty("user.home"), ".kiosco-sistema");

    // Lee y guarda las opciones (y revisa el permiso al guardar).
    private final ConfiguracionService cfg;
    // Genera los respaldos de la base y el script de respaldo diario.
    private final BackupService backupService;
    // Quien está usando el sistema: para el permiso y para Logs.
    private final Usuario usuarioActual;

    // Un campo de texto por opción; se llenan en cargar() y se leen en guardar().
    private JTextField txtNombre, txtDireccion, txtTelefono;
    private JTextField txtCbu, txtAlias, txtBanco;
    private JTextField txtPie, txtLogo;
    // Días que tiene un cliente para pagar una deuda de fiado antes de considerarla
    // vencida.
    private JTextField txtPlazoFiado;
    // Porcentaje del stock mínimo a partir del cual se avisa "stock bajo".
    private JTextField txtStockPorcentaje;
    // Tope de descuento (% de la venta) para quienes no son administrador.
    private JTextField txtDescuentoMaximo;
    // Minutos sin actividad tras los cuales se bloquea la pantalla (0 = nunca).
    private JTextField txtBloqueoMinutos;
    private JTextField txtCarpetaBackup;

    // Arma la ventana y la llena con lo guardado.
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

    // Abre la ventana para elegir una imagen y pone su ruta en el campo del logo (todavía no se guarda).
    private void elegirLogo() {
        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("Elegir imagen de logo");
        selector.setFileFilter(new FileNameExtensionFilter("Imágenes (png, jpg, jpeg, gif)", "png", "jpg", "jpeg", "gif"));
        if (selector.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            txtLogo.setText(selector.getSelectedFile().getAbsolutePath());
        }
    }

    // Abre la ventana para elegir la carpeta de los backups y la pone en su campo.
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

    // Botón "Respaldar ahora": hace un backup ya, en la carpeta elegida.
    // Ejemplo: → "Backup creado: C:/Respaldos/kiosco_ventas_2026-11-23_183000.sql".
    // 1) Sin carpeta, avisa y no hace nada.
    // 2) mysqldump tarda unos segundos: corre en otro hilo, con el cursor de espera, así la ventana
    //    no se congela.
    // 3) Al terminar, avisa (en el hilo de la pantalla): el archivo creado, el error de backup o
    //    "sin permiso". El cursor vuelve a la normalidad.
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

    // Botón para el backup diario: crea en la carpeta el .bat y el archivo de la contraseña, y explica
    // cómo registrarlo en el Programador de Tareas de Windows (así se hace solo, sin depender de que
    // alguien se acuerde). No guarda nada en la base.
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

    // Llena cada campo con lo guardado. Si una opción no está, su valor por defecto: el nombre
    // "KIOSCO", los números de ConfiguracionService y, para los backups, ~/.kiosco-sistema/backups.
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

    // Lee un campo de número; si está mal, avisa y devuelve null.
    // Ejemplo: plazo "quince" → "El plazo para pagar el fiado (días) tiene que ser un número entero.".
    // Se revisa ANTES de guardar: si no, un texto que no es número se guardaría y después se usaría
    // el valor por defecto sin que nadie lo note.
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

    // Botón "Guardar".
    // 1) Revisa los cuatro números: plazo del fiado (0 o más), aviso de stock (1 o más), descuento
    //    máximo (0 a 100) y minutos de bloqueo (0 o más). Ante el primer error, avisa y no guarda nada.
    // 2) Revisa el logo y lo copia a la carpeta del programa.
    // 3) Guarda cada opción (el service pide el permiso en cada una y deja Logs).
    // 4) El nombre y el logo se ven enseguida en la ventana principal.
    // No es una sola transacción para todas: por eso se revisa todo antes de guardar.
    private void guardar() {
        try {
            // 1) Validar los números antes de escribir nada.
            Integer plazoFiado = leerEntero(txtPlazoFiado, "El plazo para pagar el fiado (días)", 0);
            if (plazoFiado == null)
                return;

            // Mínimo 1: con 0 el aviso de stock bajo no saltaría nunca.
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

            // 4) Nombre y logo nuevos, ya en la ventana principal (sin cerrar sesión).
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

    // Revisa el logo (que exista, sea PNG, JPG, JPEG o GIF y se pueda abrir) y lo copia a la carpeta
    // del programa como "logo.png" (o la extensión que tenga). Devuelve la ruta de la copia.
    // ¿Por qué copiarlo? Así el login lo sigue mostrando aunque el archivo original se mueva o se borre.
    // Si no sirve, lanza un error.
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

    // La extensión en minúscula, sin el punto. Ejemplo: "Logo.PNG" → "png"; sin extensión → "".
    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    // ═══════════════ DISEÑO: cómo se ve (crear, acomodar, colores) ═══════════════

    // Arma el formulario de Configuración, por secciones, con etiquetas a la izquierda y campos a la
    // derecha (con barra para bajar si no entra).
    // Ejemplo: DATOS DEL LOCAL / Nombre del local: [KiosMar] ... VENTAS / Descuento máximo (% de la venta): [10]
    // 1) Los datos generales (local, transferencia, fiado, stock, ventas, seguridad y ticket).
    // 2) El logo del login.
    // 3) El respaldo de la base.
    // 4) Abajo, "Guardar".
    // Los valores se cargan después, en cargar().
    private void construirPantalla() {
        setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        // 1) a 3) Las secciones, una debajo de la otra.
        int y = 0;
        y = agregarDatosGenerales(form, g, y);
        y = agregarLogo(form, g, y);
        agregarRespaldo(form, g, y);

        JScrollPane scrollForm = new JScrollPane(form,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollForm.setBorder(null);
        scrollForm.getVerticalScrollBar().setUnitIncrement(16);
        add(scrollForm, BorderLayout.CENTER);

        // 4) Guardar.
        add(armarBotonGuardar(), BorderLayout.SOUTH);
    }

    // Las secciones generales, cada una con su título:
    // DATOS DEL LOCAL (nombre, dirección, teléfono), TRANSFERENCIA (CBU, alias y banco que se le
    // dictan al cliente), FIADO (plazo para pagar), STOCK (cuándo avisar), VENTAS (descuento máximo),
    // SEGURIDAD (minutos sin usar para bloquear) y TICKET / LOGIN (pie del ticket).
    // Devuelve la fila siguiente, para seguir agregando debajo.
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

    // El logo: la ruta del archivo y un botón para elegirlo. Ejemplo: "C:\KiosMar\logo.png".
    // Devuelve la fila siguiente.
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

    // RESPALDO DE LA BASE DE DATOS: la carpeta ("Examinar...") y dos botones: "Respaldar Ahora" y
    // "Generar Script para Tarea Programada" (para que Windows haga el respaldo solo, todos los días).
    // Devuelve la fila siguiente.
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

    // El botón Guardar, abajo a la derecha.
    private JPanel armarBotonGuardar() {
        JButton btnGuardar = new JButton("Guardar");
        btnGuardar.addActionListener(e -> guardar());
        JPanel pBot = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        pBot.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        pBot.add(btnGuardar);
        return pBot;
    }

    // Un título de sección en negrita, a lo ancho. Ejemplo: "DATOS DEL LOCAL". Devuelve la fila siguiente.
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

    // Una fila "Etiqueta: [campo]" y devuelve el campo. Ejemplo: campo(form, g, 3, "CBU:").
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
