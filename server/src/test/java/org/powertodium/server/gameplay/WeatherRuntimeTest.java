package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class WeatherRuntimeTest {
    @Test void weatherStatePersistsAndExpiresAfterTicks()throws Exception{
        var file=Files.createTempDirectory("powertodium-weather").resolve("weather.dat");
        WeatherRuntime weather=new WeatherRuntime(file);
        assertTrue(weather.setWeather("thunder",2));
        assertEquals("thunder",weather.weather());
        WeatherRuntime reloaded=new WeatherRuntime(file);assertEquals(new WeatherRuntime.State("thunder",2),reloaded.state());
        assertFalse(reloaded.tick());assertEquals("thunder",reloaded.weather());
        assertTrue(reloaded.tick());assertEquals("clear",reloaded.weather());
        WeatherRuntime finalReload=new WeatherRuntime(file);assertEquals("clear",finalReload.weather());
    }
    @Test void rejectsInvalidWeatherAndDuration()throws Exception{
        WeatherRuntime weather=new WeatherRuntime(Files.createTempDirectory("powertodium-weather-invalid").resolve("weather.dat"));
        assertFalse(weather.setWeather("snow",100));assertFalse(weather.setWeather("rain",-1));assertFalse(weather.setWeather("rain",72001));
        assertEquals("clear",weather.weather());
    }
}
