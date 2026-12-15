package com.venfit.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 아무도 듣지 않는 포트를 DB로 줘서 DB가 끊긴 상태를 만든다
@SpringBootTest(properties = "spring.datasource.url=jdbc:postgresql://localhost:1/venfit")
@AutoConfigureMockMvc
class HealthProbeTests {

	@Autowired
	MockMvc mvc;

	@Test
	void livenessIgnoresDatabase() throws Exception {
		mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
	}

	@Test
	void readinessFailsWithoutDatabase() throws Exception {
		mvc.perform(get("/actuator/health/readiness")).andExpect(status().isServiceUnavailable());
	}

}
