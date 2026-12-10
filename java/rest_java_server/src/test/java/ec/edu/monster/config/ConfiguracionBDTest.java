package ec.edu.monster.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ec.edu.monster.config.Entorno.ErrorEntorno;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfiguracionBDTest {

    @TempDir
    Path temporal;

    @AfterEach
    void limpiar() {
        ConfiguracionBD.reiniciar();
    }

    private Entorno entornoCon(String contenido) throws IOException {
        Files.writeString(temporal.resolve("pom.xml"), "<project/>");
        Files.writeString(temporal.resolve(".env"), contenido);
        return Entorno.cargar(List.of(temporal), nombre -> null, Map.of());
    }

    // ---------- variables ----------

    @Test
    void leeLasTresVariablesDelEntornoEnUso() throws IOException {
        ConfiguracionBD.usarEntorno(entornoCon("DB_URL=jdbc:mysql://h/db\nDB_USER=app\nDB_PASSWORD=secreta"));

        assertEquals("jdbc:mysql://h/db", ConfiguracionBD.url());
        assertEquals("app", ConfiguracionBD.usuario());
        assertEquals("secreta", ConfiguracionBD.clave());
    }

    @Test
    void validarNombraLaVariableQueFalta() throws IOException {
        Entorno incompleto = entornoCon("DB_URL=jdbc:mysql://h/db\nDB_USER=app");

        String mensaje = assertThrows(ErrorEntorno.class, () -> ConfiguracionBD.validar(incompleto)).getMessage();

        assertTrue(mensaje.contains(ConfiguracionBD.VARIABLE_CLAVE), mensaje);
        assertDoesNotThrow(() -> ConfiguracionBD.validar(entornoCon("DB_URL=u\nDB_USER=a\nDB_PASSWORD=c")));
    }

    @Test
    void describirOcultaLaClave() throws IOException {
        String resumen = ConfiguracionBD.describir(entornoCon("DB_URL=jdbc:x\nDB_USER=app\nDB_PASSWORD=secreta"));

        assertTrue(resumen.contains("DB_URL=jdbc:x"), resumen);
        assertTrue(resumen.contains("DB_PASSWORD=" + Entorno.OCULTO), resumen);
        assertFalse(resumen.contains("secreta"), resumen);
    }

    // ---------- parámetros de la URL ----------

    @Test
    void anadeLosParametrosQueFaltanCuandoLaUrlNoTieneNinguno() {
        assertEquals("jdbc:mysql://h:3306/ejemplo?serverTimezone=UTC&connectTimeout=10000",
                ConfiguracionBD.conParametros("jdbc:mysql://h:3306/ejemplo",
                        "serverTimezone=UTC", "connectTimeout=10000"));
    }

    @Test
    void conservaLosParametrosPropiosDeLaUrl() {
        assertEquals("jdbc:mysql://h/ejemplo?sslMode=REQUIRED&connectTimeout=10000",
                ConfiguracionBD.conParametros("jdbc:mysql://h/ejemplo?sslMode=REQUIRED", "connectTimeout=10000"));
    }

    @Test
    void reemplazaUnParametroQueYaEstaba() {
        assertEquals("jdbc:mysql://h/ejemplo?useSSL=false&connectTimeout=5",
                ConfiguracionBD.conParametros("jdbc:mysql://h/ejemplo?connectTimeout=99&useSSL=false",
                        "connectTimeout=5"));
    }

    @Test
    void serverTimezoneYConnectionTimeZoneSonElMismoParametro() {
        assertEquals("jdbc:mysql://h/ejemplo?serverTimezone=UTC",
                ConfiguracionBD.conParametros("jdbc:mysql://h/ejemplo?connectionTimeZone=America/Guayaquil",
                        "serverTimezone=UTC"));
    }

    @Test
    void unaUrlConInterrogacionFinalNoDejaSeparadoresSobrantes() {
        assertEquals("jdbc:mysql://h/ejemplo?a=1", ConfiguracionBD.conParametros("jdbc:mysql://h/ejemplo?", "a=1"));
    }

    @Test
    void unParametroSinValorEnLaUrlNoRompeNada() {
        assertEquals("jdbc:mysql://h/ejemplo?flag&a=1", ConfiguracionBD.conParametros("jdbc:mysql://h/ejemplo?flag", "a=1"));
    }
}
