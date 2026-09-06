package com.kiosco.ui;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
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
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

import com.kiosco.service.ConfiguracionService;

/**
 * Configuracion del local: nombre, datos de contacto, datos de transferencia
 * (CBU/Alias/Banco) y logo del login.
 */
public class ConfiguracionFrame extends JInternalFrame {

    private static final Path APP_CONFIG_DIR = Path.of(System.getProperty("user.home"), ".kiosco-sistema");

    private final ConfiguracionService cfg;
    private final com.kiosco.model.Usuario usuarioActual;

    private JTextField txtNombre, txtDireccion, txtTelefono;
    private JTextField txtCbu, txtAlias, txtBanco;
    private JTextField txtPie, txtLogo;
    private JTextField txtPlazoFiado;
    private JTextField txtStockPorcentaje;

    public ConfiguracionFrame(com.kiosco.model.Usuario usuarioActual) {
        super("Configuración del Sistema", true, true, true, true);
        this.usuarioActual = usuarioActual;
        this.cfg = new ConfiguracionService();
        initUI();
        cargar();
        setSize(640, 520);
    }

    private void initUI() {
        setLayout(new BorderLayout());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        int y = 0;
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

        y = seccion(form, g, y, "TICKET / LOGIN");
        txtPie = campo(form, g, y++, "Pie del ticket:");

        g.gridx = 0;
        g.gridy = y;
        g.weightx = 0;
        form.add(new JLabel("Logo (login):"), g);
        txtLogo = new JTextField(22);
        JButton btnExaminar = new JButton("Examinar...");
        btnExaminar.addActionListener(e -> elegirLogo());
        JPanel pLogo = new JPanel(new BorderLayout(6, 0));
        pLogo.add(txtLogo, BorderLayout.CENTER);
        pLogo.add(btnExaminar, BorderLayout.EAST);
        g.gridx = 1;
        g.gridy = y++;
        g.weightx = 1.0;
        form.add(pLogo, g);

        add(form, BorderLayout.CENTER);

        JButton btnGuardar = new JButton("Guardar");
        btnGuardar.addActionListener(e -> guardar());
        JPanel pBot = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT));
        pBot.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        pBot.add(btnGuardar);
        add(pBot, BorderLayout.SOUTH);
    }

    private int seccion(JPanel form, GridBagConstraints g, int y, String titulo) {
        JLabel l = new JLabel(titulo);
        l.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        l.setForeground(com.kiosco.util.Theme.TEXT_SECONDARY);
        g.gridx = 0;
        g.gridy = y;
        g.gridwidth = 2;
        g.weightx = 0;
        form.add(l, g);
        g.gridwidth = 1;
        return y + 1;
    }

    private JTextField campo(JPanel form, GridBagConstraints g, int y, String label) {
        g.gridx = 0;
        g.gridy = y;
        g.weightx = 0;
        form.add(new JLabel(label), g);
        JTextField tf = new JTextField(22);
        g.gridx = 1;
        g.weightx = 1.0;
        form.add(tf, g);
        return tf;
    }

    private void elegirLogo() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Elegir imagen de logo");
        fc.setFileFilter(new FileNameExtensionFilter("Imágenes (png, jpg, jpeg, gif)", "png", "jpg", "jpeg", "gif"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            txtLogo.setText(fc.getSelectedFile().getAbsolutePath());
        }
    }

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
    }

    /**
     * Lee un campo numérico, o devuelve null habiendo avisado ya al usuario.
     *
     * Se valida ANTES de escribir nada: {@code getInt()} degrada al default cuando
     * el valor no es un número, así que un "treinta" guardado se aplicaría en
     * silencio como 30 y nadie se enteraría de que no quedó lo que escribió.
     */
    private Integer leerEntero(JTextField campo, String queEs, int minimo) {
        int valor;
        try {
            valor = Integer.parseInt(campo.getText().trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this,
                queEs + " tiene que ser un número entero.",
                "Validación", JOptionPane.WARNING_MESSAGE);
            campo.requestFocus();
            return null;
        }
        if (valor < minimo) {
            JOptionPane.showMessageDialog(this,
                queEs + " no puede ser menor que " + minimo + ".",
                "Validación", JOptionPane.WARNING_MESSAGE);
            campo.requestFocus();
            return null;
        }
        return valor;
    }

    private void guardar() {
        try {
            Integer plazoFiado = leerEntero(txtPlazoFiado, "El plazo para pagar el fiado (días)", 0);
            if (plazoFiado == null) return;

            // Mínimo 1: con 0 el umbral sería 0 y "bajo mínimo" no avisaría nunca,
            // que es apagar la alerta por la puerta de atrás en vez de decidirlo.
            Integer stockPorcentaje = leerEntero(txtStockPorcentaje, "El porcentaje de aviso de stock", 1);
            if (stockPorcentaje == null) return;

            String logoPath = guardarLogoLocal(txtLogo.getText().trim());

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
            txtLogo.setText(logoPath);

            JOptionPane.showMessageDialog(this,
                "Configuración guardada.\nEl nombre y el logo se verán al volver a iniciar sesión.",
                "OK", JOptionPane.INFORMATION_MESSAGE);
        } catch (com.kiosco.constants.SinPermisoException ex) {
            com.kiosco.util.UiErrores.sinPermiso(this, ex);
        } catch (SQLException ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar la configuracion", ex);
        } catch (IOException | IllegalArgumentException ex) {
            com.kiosco.util.UiErrores.operacion(this, "guardar el logo", ex);
        }
    }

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

    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
