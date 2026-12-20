package br.com.juliherms.restaurante.infra;

import br.com.juliherms.restaurante.domain.Restaurante;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class RestauranteRepository implements PanacheRepository<Restaurante> {

    public boolean existePorCnpj(String cnpj) {
        return count("cnpj", cnpj) > 0;
    }
}
