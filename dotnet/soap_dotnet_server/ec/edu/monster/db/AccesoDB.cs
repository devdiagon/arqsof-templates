using System.Data.Common;
using Microsoft.Data.SqlClient;

namespace ec.edu.monster.db;

/// <summary>
/// Entrega conexiones abiertas a la base de datos del proyecto.
/// La cadena de conexión sale de la sección ConnectionStrings de appsettings.json (o de una fuente que la
/// reemplace: variable de entorno ConnectionStrings__BaseDatos, secretos de usuario, argumentos): no hay
/// credenciales en el código. Cada operación pide su propia conexión y quien la pide la cierra.
/// </summary>
public class AccesoDB
{
    /// <summary>Nombre de la cadena en la sección ConnectionStrings de appsettings.json.</summary>
    public const string NombreCadena = "BaseDatos";

    public string CadenaConexion { get; } = "";

    public AccesoDB(IConfiguration configuracion)
    {
        var cadena = configuracion.GetConnectionString(NombreCadena);
        if (string.IsNullOrWhiteSpace(cadena))
        {
            throw new InvalidOperationException(
                "Falta la cadena de conexión «ConnectionStrings:" + NombreCadena + "». " +
                "Copie appsettings.example.json como appsettings.json (en la raíz del proyecto) y complete sus datos.");
        }
        CadenaConexion = cadena;
    }

    /// <summary>Solo para los dobles de prueba, que no abren conexiones reales.</summary>
    protected AccesoDB()
    {
    }

    /// <summary>
    /// Abre una conexión nueva. Es virtual para poder sustituirlo en las pruebas.
    /// </summary>
    public virtual DbConnection ObtenerConexion()
    {
        var conexion = new SqlConnection(CadenaConexion);
        try
        {
            conexion.Open();
            return conexion;
        }
        catch
        {
            conexion.Dispose();
            throw;
        }
    }
}
