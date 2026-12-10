package ec.edu.monster.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ec.edu.monster.config.Entorno.ErrorEntorno;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Núcleo de plantilla: se copia junto con Entorno, sin cambios. */
class EntornoTest {

    private static final Function<String, String> SIN_PROPIEDADES = nombre -> null;

    @TempDir
    Path temporal;

    /** Crea un proyecto falso: raíz con pom.xml y la carpeta donde se despliega. */
    private Path proyecto(String contenidoEnv) throws IOException {
        Path raiz = Files.createDirectories(temporal.resolve("mi proyecto"));
        Files.writeString(raiz.resolve("pom.xml"), "<project/>");
        if (contenidoEnv != null) {
            Files.writeString(raiz.resolve(".env"), contenidoEnv, StandardCharsets.UTF_8);
        }
        return raiz;
    }

    private Entorno cargar(Path inicio, Function<String, String> propiedades, Map<String, String> sistema) {
        return Entorno.cargar(List.of(inicio), propiedades, sistema);
    }

    // ---------- formato ----------

    @Test
    void leeClaveValorIgnorandoComentariosYLineasVacias() {
        Map<String, String> valores = Entorno.analizar(List.of(
                "# comentario", "", "  A = uno  ", "export B=dos", "C=tres # no es comentario"), "prueba");

        assertEquals(Map.of("A", "uno", "B", "dos", "C", "tres # no es comentario"), valores);
    }

    @Test
    void quitaComillasPeroSoloLasQueRodeanElValor() {
        Map<String, String> valores = Entorno.analizar(List.of(
                "A=\"con espacios\"", "B='simple'", "C=\"sin cerrar", "D=a\"b\""), "prueba");

        assertEquals("con espacios", valores.get("A"));
        assertEquals("simple", valores.get("B"));
        assertEquals("\"sin cerrar", valores.get("C"));
        assertEquals("a\"b\"", valores.get("D"));
    }

    @Test
    void elValorConservaIgualesYAmpersands() {
        String url = "jdbc:mysql://host:3306/db?sslMode=REQUIRED&connectionTimeZone=America/Guayaquil";

        assertEquals(url, Entorno.analizar(List.of("URL=" + url), "prueba").get("URL"));
    }

    @Test
    void ignoraLaMarcaDeOrdenDeBytesDeWindows() {
        assertEquals("1", Entorno.analizar(List.of("﻿A=1"), "prueba").get("A"));
    }

    @Test
    void unaLineaInvalidaIndicaSuNumero() {
        ErrorEntorno error = assertThrows(ErrorEntorno.class,
                () -> Entorno.analizar(List.of("A=1", "esto no es valido"), "mi.env"));

        assertTrue(error.getMessage().contains("Línea 2"), error.getMessage());
        assertTrue(error.getMessage().contains("mi.env"), error.getMessage());
        assertThrows(ErrorEntorno.class, () -> Entorno.analizar(List.of("1A=x"), "prueba"));
        assertThrows(ErrorEntorno.class, () -> Entorno.analizar(List.of("=x"), "prueba"));
    }

    // ---------- ubicación ----------

    @Test
    void subeDesdeLaCarpetaDeDespliegueHastaLaRaizDelProyecto() throws IOException {
        Path raiz = proyecto("A=1");
        Path despliegue = Files.createDirectories(raiz.resolve("target").resolve("App"));

        assertEquals(Optional.of(raiz), Entorno.raizDelProyecto(despliegue));
        assertEquals("1", cargar(despliegue, SIN_PROPIEDADES, Map.of()).obligatorio("A"));
        assertEquals(Optional.of(raiz.resolve(".env")), cargar(despliegue, SIN_PROPIEDADES, Map.of()).archivoLeido());
    }

    @Test
    void sePareEnLaPrimeraRaizYNoRecogeUnEnvAjeno() throws IOException {
        Path externa = proyecto("A=ajeno");
        Path interna = Files.createDirectories(externa.resolve("sub"));
        Files.writeString(interna.resolve("pom.xml"), "<project/>");

        Entorno entorno = cargar(interna, SIN_PROPIEDADES, Map.of());

        assertEquals(Optional.empty(), entorno.valor("A"));
        assertEquals(Optional.empty(), entorno.archivoLeido());
    }

    @Test
    void tambienReconoceProyectosGradle() throws IOException {
        Path raiz = Files.createDirectories(temporal.resolve("gradle"));
        Files.writeString(raiz.resolve("build.gradle.kts"), "");
        Files.writeString(raiz.resolve(".env"), "A=g");

        assertEquals("g", cargar(raiz.resolve("build").resolve("classes"), SIN_PROPIEDADES, Map.of()).obligatorio("A"));
    }

    @Test
    void laVariableEnvFileIndicaElArchivoFueraDelProyecto() throws IOException {
        Path otro = Files.writeString(temporal.resolve("otro.env"), "A=externo");

        Entorno entorno = cargar(temporal, SIN_PROPIEDADES, Map.of(Entorno.VARIABLE_RUTA, otro.toString()));

        assertEquals("externo", entorno.obligatorio("A"));
        ErrorEntorno error = assertThrows(ErrorEntorno.class, () -> cargar(temporal, SIN_PROPIEDADES,
                Map.of(Entorno.VARIABLE_RUTA, temporal.resolve("no-existe.env").toString())));
        assertTrue(error.getMessage().contains(Entorno.VARIABLE_RUTA), error.getMessage());
    }

    @Test
    void unEnvFileGenericoDeOtraHerramientaNoSeInterpretaComoArchivoDelProyecto() throws IOException {
        Path raiz = proyecto("A=del-proyecto");
        Path ajeno = Files.writeString(temporal.resolve("apis-publicos.env"), "OTRA=1");
        Function<String, String> jvm = nombre -> "ENV_FILE".equals(nombre) ? ajeno.toString() : null;

        Entorno entorno = cargar(raiz, jvm, Map.of("ENV_FILE", ajeno.toString()));

        assertEquals("del-proyecto", entorno.obligatorio("A"));
        assertEquals(Optional.of(raiz.resolve(".env")), entorno.archivoLeido());
    }

    @Test
    void siElArchivoVieneDeLaVariableElRegistroYElErrorLoDicen() throws IOException {
        Path otro = Files.writeString(temporal.resolve("otro.env"), "A=1");
        Entorno entorno = cargar(temporal, SIN_PROPIEDADES, Map.of(Entorno.VARIABLE_RUTA, otro.toString()));

        assertTrue(entorno.describir("A").contains("indicado por " + Entorno.VARIABLE_RUTA), entorno.describir("A"));
        String mensaje = assertThrows(ErrorEntorno.class, () -> entorno.obligatorio("FALTA")).getMessage();
        assertTrue(mensaje.contains("indicado por " + Entorno.VARIABLE_RUTA), mensaje);
    }

    // ---------- prioridad ----------

    @Test
    void laPrioridadEsJvmLuegoEnvLuegoVariablesDelSistema() throws IOException {
        Path raiz = proyecto("ESTA=del-env\nSOLO_ENV=env");
        Map<String, String> sistema = Map.of("ESTA", "del-sistema", "SOLO_SO", "so");
        Function<String, String> jvm = nombre -> "ESTA".equals(nombre) ? "de-la-jvm" : null;

        assertEquals("de-la-jvm", cargar(raiz, jvm, sistema).obligatorio("ESTA"));
        assertEquals("del-env", cargar(raiz, SIN_PROPIEDADES, sistema).obligatorio("ESTA"));
        assertEquals("so", cargar(raiz, SIN_PROPIEDADES, sistema).obligatorio("SOLO_SO"));
        assertEquals(".env", cargar(raiz, SIN_PROPIEDADES, sistema).origen("SOLO_ENV"));
        assertEquals("variable de entorno", cargar(raiz, SIN_PROPIEDADES, sistema).origen("SOLO_SO"));
        assertEquals("propiedad de la JVM", cargar(raiz, jvm, sistema).origen("ESTA"));
    }

    @Test
    void unValorEnBlancoCuentaComoAusente() throws IOException {
        Path raiz = proyecto("A=\nB=   ");

        Entorno entorno = cargar(raiz, SIN_PROPIEDADES, Map.of("A", "del-sistema"));

        assertEquals("del-sistema", entorno.obligatorio("A"));
        assertEquals(Optional.empty(), entorno.valor("B"));
    }

    // ---------- errores claros ----------

    @Test
    void siFaltaElArchivoElMensajeDiceDondeSeEsperabaYComoCorregirlo() throws IOException {
        Path raiz = proyecto(null);

        String mensaje = assertThrows(ErrorEntorno.class,
                () -> cargar(raiz, SIN_PROPIEDADES, Map.of()).obligatorio("DB_URL")).getMessage();

        assertTrue(mensaje.contains("DB_URL"), mensaje);
        assertTrue(mensaje.contains(raiz.resolve(".env").toString()), mensaje);
        assertTrue(mensaje.contains("no existe"), mensaje);
        assertTrue(mensaje.contains("copie .env.example"), mensaje);
    }

    @Test
    void siElArchivoNoDefineLaVariableLoDice() throws IOException {
        Path raiz = proyecto("OTRA=1");

        String mensaje = assertThrows(ErrorEntorno.class,
                () -> cargar(raiz, SIN_PROPIEDADES, Map.of()).obligatorio("DB_URL")).getMessage();

        assertTrue(mensaje.contains("no define DB_URL"), mensaje);
    }

    @Test
    void sinRaizDeProyectoPideIndicarElArchivo() throws IOException {
        Path suelto = Files.createDirectories(temporal.resolve("suelto"));
        // La carpeta temporal del sistema no debe tener un pom.xml encima para que la prueba sea válida
        if (Entorno.raizDelProyecto(suelto).isPresent()) {
            return;
        }

        String mensaje = assertThrows(ErrorEntorno.class,
                () -> cargar(suelto, SIN_PROPIEDADES, Map.of()).obligatorio("DB_URL")).getMessage();

        assertTrue(mensaje.contains("No se encontró la raíz del proyecto"), mensaje);
        assertTrue(mensaje.contains(Entorno.VARIABLE_RUTA), mensaje);
    }

    // ---------- secretos ----------

    @Test
    void describirNuncaMuestraLosSecretos() throws IOException {
        Path raiz = proyecto("DB_URL=jdbc:x\nDB_USER=app\nDB_PASSWORD=superclave\nAPI_TOKEN=abc\nSECRET_KEY=k");

        String resumen = cargar(raiz, SIN_PROPIEDADES, Map.of())
                .describir("DB_URL", "DB_USER", "DB_PASSWORD", "API_TOKEN", "SECRET_KEY", "NO_EXISTE");

        assertTrue(resumen.contains("DB_URL=jdbc:x [.env]"), resumen);
        assertTrue(resumen.contains("DB_USER=app"), resumen);
        assertTrue(resumen.contains("DB_PASSWORD=" + Entorno.OCULTO), resumen);
        assertTrue(resumen.contains("NO_EXISTE=(sin definir)"), resumen);
        for (String secreto : List.of("superclave", "abc", "=k ")) {
            assertFalse(resumen.contains(secreto), resumen);
        }
    }
}
