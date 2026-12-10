using ec.edu.monster.db;
using Microsoft.Extensions.Configuration;
using Xunit;

namespace ec.edu.monster.pruebas;

public class AccesoDBPruebas
{
    private static IConfiguration Configuracion(string? cadena) =>
        new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:" + AccesoDB.NombreCadena] = cadena
            })
            .Build();

    [Fact]
    public void TomaLaCadenaDeLaConfiguracion()
    {
        var acceso = new AccesoDB(Configuracion("Server=localhost,1433;Database=ejemplo"));

        Assert.Equal("Server=localhost,1433;Database=ejemplo", acceso.CadenaConexion);
    }

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("   ")]
    public void SinCadenaExplicaQueFaltaYComoCorregirlo(string? cadena)
    {
        var error = Assert.Throws<InvalidOperationException>(() => new AccesoDB(Configuracion(cadena)));

        Assert.Contains("ConnectionStrings:" + AccesoDB.NombreCadena, error.Message);
        Assert.Contains("appsettings.example.json", error.Message);
    }

    [Fact]
    public void UnaVariableDeEntornoReemplazaLaDelArchivo()
    {
        // Mismo orden que WebApplication.CreateBuilder: el archivo primero, las variables de entorno después.
        var configuracion = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:" + AccesoDB.NombreCadena] = "del-archivo"
            })
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["ConnectionStrings:" + AccesoDB.NombreCadena] = "de-la-variable"
            })
            .Build();

        Assert.Equal("de-la-variable", new AccesoDB(configuracion).CadenaConexion);
    }
}
