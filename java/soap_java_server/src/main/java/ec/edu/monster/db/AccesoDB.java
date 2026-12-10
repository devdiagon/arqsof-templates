package ec.edu.monster.db;

import ec.edu.monster.config.ConfiguracionBD;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Entrega conexiones abiertas a la base de datos del proyecto.
 * La URL, el usuario y la contraseña salen del archivo {@code .env} (ver {@link ConfiguracionBD}):
 * no hay credenciales en el código. Cada operación pide su propia conexión y quien la pide la cierra.
 */
@ApplicationScoped
public class AccesoDB {

    private static final String DRIVER = "com.mysql.cj.jdbc.Driver";

    /** Parámetros que el código necesita siempre; se imponen sobre los que traiga la URL del {@code .env}. */
    private static final String[] PARAMETROS = {"serverTimezone=UTC", "connectTimeout=10000"};

    /**
     * Abre una conexión nueva. Es un método de instancia para poder sustituirlo en las pruebas.
     */
    public Connection obtenerConexion() throws SQLException {
        try {
            Class.forName(DRIVER);
        } catch (ClassNotFoundException e) {
            throw new SQLException("No se encontró el driver JDBC de MySQL", e);
        }
        String url = ConfiguracionBD.conParametros(ConfiguracionBD.url(), PARAMETROS);
        return DriverManager.getConnection(url, ConfiguracionBD.usuario(), ConfiguracionBD.clave());
    }
}
