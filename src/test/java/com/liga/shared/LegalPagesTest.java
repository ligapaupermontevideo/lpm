package com.liga.shared;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The privacy policy and terms of service Google's consent screen links
 * to: public pages, reachable from every page's footer, with a way to
 * contact the organizers.
 */
class LegalPagesTest {

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    class WithoutContactEmail {

        @Autowired
        MockMvc mockMvc;

        @Test
        void privacyPolicyIsPublicAndOffersWhatsApp() throws Exception {
            mockMvc.perform(get("/privacidad"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<h2>Política de privacidad</h2>")))
                    .andExpect(content().string(containsString("Tu cédula nunca se muestra")))
                    .andExpect(content().string(containsString("href=\"https://wa.me/59800000000\"")))
                    .andExpect(content().string(not(containsString("mailto:"))));
        }

        @Test
        void termsOfServiceIsPublicAndOffersWhatsApp() throws Exception {
            mockMvc.perform(get("/condiciones"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<h2>Condiciones del servicio</h2>")))
                    .andExpect(content().string(containsString("href=\"https://wa.me/59800000000\"")))
                    .andExpect(content().string(containsString("href=\"/privacidad\"")));
        }

        @Test
        void homePageFooterLinksBothPages() throws Exception {
            mockMvc.perform(get("/"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("class=\"footer-links\"")))
                    .andExpect(content().string(containsString("href=\"/privacidad\"")))
                    .andExpect(content().string(containsString("href=\"/condiciones\"")));
        }
    }

    @Nested
    @SpringBootTest(properties = "liga.contact.email=organizadores@example.com")
    @AutoConfigureMockMvc
    class WithContactEmail {

        @Autowired
        MockMvc mockMvc;

        @Test
        void bothPagesShowTheEmail() throws Exception {
            for (String page : new String[] {"/privacidad", "/condiciones"}) {
                mockMvc.perform(get(page))
                        .andExpect(status().isOk())
                        .andExpect(content().string(containsString("href=\"mailto:organizadores@example.com\"")));
            }
        }
    }
}
