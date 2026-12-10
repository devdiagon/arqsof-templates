package ec.edu.monster.config;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * Carga y valida la configuración al desplegar: si falta el {@code .env} o una variable, el despliegue
 * falla ahora con un mensaje claro en el log de Payara (server.log), y no en la primera consulta.
 * Busca el {@code .env} subiendo desde la carpeta real de la aplicación hasta la raíz del proyecto.
 */
@WebListener
public class CicloVidaListener implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(CicloVidaListener.class.getName());

    @Override
    public void contextInitialized(ServletContextEvent evento) {
        try {
            String raiz = evento.getServletContext().getRealPath("/");
            Entorno entorno = raiz == null ? Entorno.cargar() : Entorno.cargar(Path.of(raiz));
            ConfiguracionBD.validar(entorno);
            LOG.info(() -> ConfiguracionBD.describir(entorno));
            ConfiguracionBD.usarEntorno(entorno);
        } catch (Entorno.ErrorEntorno e) {
            LOG.severe(() -> "No se puede iniciar la aplicación. " + e.getMessage());
            throw e;
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent evento) {
        ConfiguracionBD.reiniciar();
    }
}
