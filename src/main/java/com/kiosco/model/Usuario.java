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
// IMPORTANTE: necesario para hasPermission()
import com.kiosco.util.PermissionManager;
import org.hibernate.Hibernate;

/**
 * Entidad JPA mapeada a la tabla 'usuarios'.
 *
 * Sigue siendo el mismo POJO que usa el resto del sistema (UI, servicios):
 * las anotaciones solo aplican dentro de un EntityManager. Acceso por campos.
 */
@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    // La columna en BD se llama "password"; en Java es passwordHash (hash BCrypt).
    @Column(name = "password", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "apellido", length = 100)
    private String apellido;

    @Column(name = "email", length = 100)
    private String email;

    // Muchos usuarios -> un rol. EAGER: el rol se necesita en casi toda
    // operacion de seguridad, asi que se carga junto con el usuario.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "rol_id", nullable = false)
    private Rol rol;

    @Column(name = "activo")
    private Boolean activo;

    // La BD asigna el valor por defecto (CURRENT_TIMESTAMP); JPA no lo escribe.
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Columna REAL en la tabla usuarios (NO transient): el DAO la lee en el
    // login y la escribe al crear usuarios y al resetear contrasenas.
    @Column(name = "debe_cambiar_password")
    private boolean debeCambiarPassword;

    public Usuario() {
        this.debeCambiarPassword = false;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    // getPassword()/setPassword() fueron eliminados a proposito: su nombre invitaba a
    // escribir una contrasena en texto plano directo sobre el campo passwordHash (que
    // es lo que hacia UsuarioDialog). El unico camino valido para fijar una contrasena
    // es UsuarioService.save(Usuario, String, Usuario) o updatePassword(), que hashean
    // con BCrypt. setPasswordHash() recibe un hash ya calculado, nunca texto plano.
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public boolean isDebeCambiarPassword() { return debeCambiarPassword; }
    public void setDebeCambiarPassword(boolean debeCambiarPassword) { this.debeCambiarPassword = debeCambiarPassword; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellido() { return apellido; }
    public void setApellido(String apellido) { this.apellido = apellido; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public Rol getRol() { return rol; }
    public void setRol(Rol rol) { this.rol = rol; }

    /** Null-safe: la columna admite NULL, y un usuario sin marca no esta activo. */
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }

    public String getNombreCompleto() {
        if (apellido == null || apellido.isEmpty()) return nombre;
        return nombre + " " + apellido;
    }

    // --------------------------------------------------------------------------
    // Puente que conecta al Usuario con el PermissionManager (lo usan las vistas)
    // --------------------------------------------------------------------------
    public boolean hasPermission(String permiso) {
        return PermissionManager.getInstance().hasPermission(this, permiso);
    }

    // Auxiliar para verificar si es ADMIN directamente
    public boolean isAdmin() {
        return rol != null && rol.getNombre() != null && rol.getNombre().toUpperCase().contains("ADMIN");
    }

    @Override
    public String toString() {
        return username;
    }

    /**
     * Igualdad por identidad de base: el id. Dos precauciones propias de JPA:
     *
     * 1. Hibernate.getClass() y no getClass() pelado. Una relacion LAZY entrega un
     *    proxy, que es una subclase generada, y el getClass() del proxy NO es igual
     *    al de la instancia real de la misma fila. Verificado contra esta base: el
     *    cliente id 1 cargado como proxy y cargado directo da getClass() distintos,
     *    asi que un equals() con getClass() los daria por distintos siendo la misma
     *    fila. Hibernate.getClass() desenvuelve el proxy y devuelve la clase real.
     *
     * 2. id null = entidad transitoria: solo es igual a si misma. Dos objetos nuevos
     *    con los mismos datos son cosas distintas mientras no se persistan, porque
     *    todavia no hay identidad de base que comparar.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Integer otroId = ((Usuario) o).getId();
        return id != null && id.equals(otroId);
    }

    /**
     * Constante por clase, a proposito, y no derivado del id: al persistir, el id
     * pasa de null a un valor real, y un hashCode que dependiera de el cambiaria,
     * dejando a la entidad perdida dentro de cualquier HashSet donde ya estuviera.
     *
     * Se usa la clase literal y no getClass(), por lo mismo del punto 1: getClass()
     * sobre un proxy da otra clase, o sea otro hash, y el proxy y su instancia real
     * caerian en buckets distintos del Set.
     */
    @Override
    public int hashCode() {
        return Usuario.class.hashCode();
    }
}
