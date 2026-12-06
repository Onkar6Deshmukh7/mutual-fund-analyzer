package dev.mfanalyzer.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.mfanalyzer.engine.*;
import dev.mfanalyzer.importer.CasParser;
import dev.mfanalyzer.service.LedgerStore;
import dev.mfanalyzer.service.NavStore;
import dev.mfanalyzer.service.NavJob;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired LedgerStore ledger;
    @Autowired NavStore navStore;
    private Cookie account() throws Exception {
        var response = mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("email", UUID.randomUUID()+"@example.test", "password", "integration-pass-123"))))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(response.getHeader("Set-Cookie").contains("HttpOnly"));
        assertTrue(response.getHeader("Set-Cookie").contains("SameSite=Strict"));
        return response.getCookie("MF_SESSION");
    }
    @Test void requiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(get("/api/portfolio")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/register").contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        mvc.perform(get("/api/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
    }
    @Test void samplePortfolioIsIsolatedAndAccountDeletionRevokesAccess() throws Exception {
        Cookie owner = account(), other = account();
        mvc.perform(post("/api/demo").cookie(owner).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.added").value(22));
        mvc.perform(get("/api/portfolio").cookie(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.holdings.length()").value(3))
                .andExpect(jsonPath("$.demo").value(true)).andExpect(jsonPath("$.history.length()").value(25));
        mvc.perform(get("/api/portfolio").cookie(other)).andExpect(status().isOk()).andExpect(jsonPath("$.holdings").isEmpty());
        mvc.perform(put("/api/schemes/INF000000001/classification").cookie(other).with(csrf()).contentType("application/json").content("{\"asset\":\"EQUITY_STT\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/schemes/INF000000001/comparison").cookie(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.method").value("MEASURED"));
        mvc.perform(delete("/api/account").cookie(owner).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/portfolio").cookie(owner)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/portfolio").cookie(other)).andExpect(status().isOk());
    }
    @Test void uploadPdfDeduplicatesAndExportsExactGains() throws Exception {
        Cookie owner = account(); byte[] pdf = pdf();
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/test-fixtures"));
        java.nio.file.Files.write(java.nio.file.Path.of("build/test-fixtures/synthetic-cas.pdf"), pdf);
        for (int repeat = 0; repeat < 2; repeat++) {
            mvc.perform(multipart("/api/imports").file(new MockMultipartFile("file", "synthetic.pdf", "application/pdf", pdf)).cookie(owner).with(csrf()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(repeat == 0 ? 3 : 0)).andExpect(jsonPath("$.duplicates").value(repeat == 0 ? 0 : 3));
        }
        mvc.perform(get("/api/imports").cookie(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/reports/2024").cookie(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.gain").value(560))
                .andExpect(jsonPath("$.rows.length()").value(2)).andExpect(jsonPath("$.rows[0].tax.term").value("NEEDS_REVIEW"));
        mvc.perform(put("/api/schemes/INF999999999/classification").cookie(owner).with(csrf()).contentType("application/json").content("{\"asset\":\"EQUITY_STT\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/reports/2024/csv").cookie(owner)).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Not tax advice")));
    }
    @Test void malformedAndUnsupportedUploadsAreAtomic() throws Exception {
        Cookie owner = account();
        mvc.perform(multipart("/api/imports").file(new MockMultipartFile("file", "bad.pdf", "application/pdf", "not pdf".getBytes())).cookie(owner).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/imports").cookie(owner)).andExpect(jsonPath("$.length()").value(0));
    }
    @Test void occurrenceDedupeRetainsGenuineIdenticalPurchases() {
        UUID user = UUID.randomUUID(); db.update("INSERT INTO app_user(id,email,password_hash) VALUES (?,?,?)", user, user+"@example.test", "unused");
        var tx1 = new Transaction("SYNTHETIC", "TEST-OCCURRENCE", LocalDate.of(2023,1,1),0,Transaction.Type.PURCHASE,BigDecimal.ONE,BigDecimal.TEN);
        var tx2 = new Transaction("SYNTHETIC", "TEST-OCCURRENCE", LocalDate.of(2023,1,1),1,Transaction.Type.PURCHASE,BigDecimal.ONE,BigDecimal.TEN);
        var p = new CasParser.Parsed("TEST",List.of(new CasParser.Fund("TEST-OCCURRENCE","Test","DIRECT","GROWTH")),List.of(tx1,tx2),List.of());
        assertEquals(2,ledger.save(user,p).added()); assertEquals(0,ledger.save(user,p).added()); assertEquals(2,ledger.transactions(user).size());
    }
    @Test void overlappingStatementsAndCorrectionsCannotDoubleUnits() {
        UUID user=UUID.randomUUID();db.update("INSERT INTO app_user(id,email,password_hash) VALUES (?,?,?)",user,user+"@example.test","unused");
        var parser=new CasParser();
        String header="CAMS Detailed Statement\nFolio No: OVERLAP\nSynthetic Fund Direct Growth ISIN: INF888888888\n";
        var first=parser.parse(header+"Opening Unit Balance: 0\n01-Jan-2023 Purchase 1000 100 10 100\n01-Feb-2023 Purchase 600 50 12 150\nClosing Unit Balance: 150");
        assertEquals(2,ledger.save(user,first).added());
        var overlap=parser.parse(header+"Opening Unit Balance: 100\n01-Feb-2023 Purchase 600 50 12 150\nClosing Unit Balance: 150");
        assertEquals(0,ledger.save(user,overlap).added());
        var conflict=parser.parse(header+"Opening Unit Balance: 0\n01-Jan-2023 Purchase 1100 100 11 100\n01-Feb-2023 Purchase 600 50 12 150\nClosing Unit Balance: 150");
        assertThrows(IllegalArgumentException.class,()->ledger.save(user,conflict));
        assertEquals(2,ledger.transactions(user).size());assertEquals(2,ledger.imports(user).size());
    }
    @Test void navDownloadRetriesThenPersistsPriceAndHealth() throws Exception {
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var attempts=new java.util.concurrent.atomic.AtomicInteger();
        String date=LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).format(java.time.format.DateTimeFormatter.ofPattern("dd-MMM-uuuu",Locale.ENGLISH));
        server.createContext("/nav", exchange->{
            int attempt=attempts.incrementAndGet();String body=attempt==1?"temporary failure":"123;INF777777777;-;Synthetic NAV Fund;Direct Plan;Growth;123.45;"+date;
            byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.sendResponseHeaders(attempt==1?503:200,bytes.length);
            try(var out=exchange.getResponseBody()){out.write(bytes);}
        });server.start();
        try{
            var job=new NavJob(db,navStore,false,java.net.URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/nav"));job.refresh();
            assertEquals(2,attempts.get());assertEquals("SUCCESS",job.status().get("status"));
            assertEquals(0,new BigDecimal("123.45").compareTo(db.queryForObject("SELECT nav FROM nav_price WHERE scheme_id='INF777777777'",BigDecimal.class)));
        }finally{server.stop(0);}
    }
    public static byte[] pdf() throws Exception {
        try(var doc = new PDDocument();var bytes = new ByteArrayOutputStream()) {
            var page = new PDPage();doc.addPage(page);
            try(var content = new PDPageContentStream(doc,page)) {
                content.beginText();content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),9);content.newLineAtOffset(25,750);content.setLeading(16);
                for (String line : List.of("SYNTHETIC CAMS detailed CAS test fixture", "Folio No: TEST-123", "Test Fund Direct Growth ISIN: INF999999999",
                        "Opening Unit Balance: 0.000", "01-Apr-2023 Purchase 1000.00 100.000 10.000 100.000",
                        "01-May-2023 Purchase 600.00 50.000 12.000 150.000", "01-Apr-2024 Redemption (1800.00) (120.000) 15.000 30.000", "Closing Unit Balance: 30.000")) {
                    content.showText(line);content.newLine();
                }
                content.endText();
            }
            doc.save(bytes);return bytes.toByteArray();
        }
    }
}
