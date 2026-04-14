package org.example.diplomskirad;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class DiplomskiRadApplication {

    public static void main(String[] args) {

        var ctx = SpringApplication.run(DiplomskiRadApplication.class, args);

    }

}
