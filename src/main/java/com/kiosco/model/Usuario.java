package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import java.time.LocalDateTime;
// Necesario para hasPermission()
import com.kiosco.util.PermissionManager;
import org.hibernate.Hibernate;

/**
 * Usuario del sistema (cajero, administrador, etc.): credenciales, datos personales,
 * rol y control de bloqueo por intentos fallidos de inicio de sesión.
 *
 * Entidad JPA (Java Persistence API: estándar de Java para mapear tablas a objetos)
 * mapeada a la tabla 'usuarios'. Colabora con Rol (qué tipo de usuario es) y con
 * PermissionManager (qué puede hacer). La contraseña se guarda como hash BCrypt
 * (algoritmo que convierte la contraseña en un texto irreversible y le agrega una "sal"
 * aleatoria), nunca en texto plano: ni siquiera quien mira la base puede leerla.
 *
 * Seguridad del inicio de sesión: tras 5 intentos fallidos seguidos la cuenta queda
 * bloqueada 15 minutos. Los contadores viven en esta entidad y los aplica
 * {@code UsuarioService}. El usuario llega a otras entidades (por ejemplo {@code Venta})
 * para saber quién hizo cada operación.
 */
@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    // Nombre con el que se inicia sesión; es único.
    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    // La columna de la base se llama "password"; en Java es passwordHash (hash BCrypt).
    @Column(name = "password", nullable = false, length = 255)
    private String passwordHash;

    // Datos personales: el nombre es obligatorio; apellido y email son opcionales.
    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "apellido", length = 100)
    private String apellido;

    @Column(name = "email", length = 100)
    private String email;

    // Muchos usuarios -> un rol. EAGER: el rol se necesita en casi toda operación de
    // seguridad, así que se carga junto con el usuario.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "rol_id", nullable = false)
    private Rol rol;

    // Si es false o null, el usuario no está habilitado. Es Boolean (objeto) y no boolean
    // porque la columna admite NULL; ver isActivo().
    @Column(name = "activo")
    private Boolean activo;

    // La base de datos asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Indica que el usuario debe cambiar su contraseña en el próximo inicio de sesión
    // (al crearlo o tras un reseteo). Se persiste: el DAO la lee en el login.
    @Column(name = "debe_cambiar_password")
    private boolean debeCambiarPassword;

    // Intentos fallidos consecutivos de inicio de sesión; vuelve a 0 al autenticar con
    // éxito. Se guarda en la base y no en memoria a propósito: si no, reiniciar el
    // programa reiniciaría el contador y se podrían probar contraseñas sin límite.
    @Column(name = "intentos_fallidos")
    private int intentosFallidos;

    // Momento hasta el cual el usuario queda bloqueado tras superar el máximo de
    // intentos. null = no bloqueado.
    @Column(name = "bloqueado_hasta")
    private LocalDateTime bloqueadoHasta;

    /** Constructor vacío que JPA necesita; deja el cambio de contraseña y los intentos fallidos en su valor inicial. */
    public Usuario() {
        this.debeCambiarPassword = false;
        this.intentosFallidos = 0;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    // No hay getPassword()/setPassword() a propósito, para no escribir una contraseña en
    // texto plano sobre passwordHash. La contraseña sólo se fija mediante
    // UsuarioService.save(Usuario, String, Usuario) o updatePassword(), que la hashean con
    // BCrypt. setPasswordHash() recibe un hash ya calculado, nunca texto plano.
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public boolean isDebeCambiarPassword() { return debeCambiarPassword; }
    public void setDebeCambiarPassword(boolean debeCambiarPassword) { this.debeCambiarPassword = debeCambiarPassword; }

    public int getIntentosFallidos() { return intentosFallidos; }
    public void setIntentosFallidos(int intentosFallidos) { this.intentosFallidos = intentosFallidos; }

    public LocalDateTime getBloqueadoHasta() { return bloqueadoHasta; }
    public void setBloqueadoHasta(LocalDateTime bloqueadoHasta) { this.bloqueadoHasta = bloqueadoHasta; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellido() { return apellido; }
    public void setApellido(String apellido) { this.apellido = apellido; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public Rol getRol() { return rol; }
    public void setRol(Rol rol) { this.rol = rol; }

    /** Null-safe: la columna admite NULL, y un usuario sin marca no está activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    /** Nombre y apellido; si no hay apellido, sólo el nombre. */
    public String getNombreCompleto() {
        if (apellido == null || apellido.isEmpty()) return nombre;
        return nombre + " " + apellido;
    }

    /** Consulta al PermissionManager si este usuario tiene el permiso indicado (lo usan las vistas). */
    public boolean hasPermission(String permiso) {
        return PermissionManager.getInstance().hasPermission(this, permiso);
    }

    /**
     * Indica si el rol del usuario es el de administrador. Se usa, por ejemplo, para
     * permitir vender con stock insuficiente: sólo el administrador puede hacerlo.
     */
    public boolean isAdmin() {
        // Comparación exacta del nombre del rol (ver Roles.esAdministrador), no "contiene ADMIN".
        return rol != null && com.kiosco.util.Roles.esAdministrador(rol.getNombre());
    }

    /** Devuelve el nombre de usuario, para mostrarlo en listas y combos de pantalla. */
    @Override
    public String toString() {
        return username;
    }

    /**
     * Igualdad por id de base. Se usa Hibernate.getClass() para que un proxy LAZY
     * (subclase generada) sea igual a la instancia real de la misma fila. Con id
     * null (entidad aún no persistida) sólo es igual a sí misma.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((Usuario) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a propósito: si dependiera del id cambiaría al persistir
     * (null -> valor) y la entidad se perdería dentro de un HashSet. Se usa la clase
     * literal porque getClass() de un proxy daría otro hash.
     */
    @Override
    public int hashCode() {
        return Usuario.class.hashCode();
    }
}
