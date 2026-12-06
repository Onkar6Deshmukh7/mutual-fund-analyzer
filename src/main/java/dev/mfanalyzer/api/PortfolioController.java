package dev.mfanalyzer.api;

import dev.mfanalyzer.engine.TaxRules;
import dev.mfanalyzer.importer.*;
import dev.mfanalyzer.service.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;

@RestController
@RequestMapping("/api")
public class PortfolioController {
    @Value("${app.sample-only:false}") private boolean sampleOnly;
    private final LedgerStore ledger; private final PortfolioService portfolios; private final ReportService reports; private final DemoService demo; private final NavJob nav;
    public PortfolioController(LedgerStore ledger, PortfolioService portfolios, ReportService reports, DemoService demo, NavJob nav) {
        this.ledger = ledger; this.portfolios = portfolios; this.reports = reports; this.demo = demo; this.nav = nav;
    }
    private UUID user(Authentication a) { return UUID.fromString(a.getName()); }
    @GetMapping("/portfolio") public PortfolioService.Snapshot portfolio(Authentication a) { return portfolios.snapshot(user(a)); }
    @GetMapping("/imports") public List<Map<String,Object>> imports(Authentication a) { return ledger.imports(user(a)); }
    @PostMapping(value="/imports", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public LedgerStore.ImportResult upload(Authentication a, @RequestParam MultipartFile file, @RequestParam(defaultValue="") String password) throws IOException {
        if (sampleOnly) throw new IllegalArgumentException("This hosted demonstration accepts sample data only. Choose Explore a sample portfolio.");
        if (file.isEmpty() || file.getSize() > 20L * 1024 * 1024) throw new IllegalArgumentException("Upload a PDF up to 20 MiB");
        if (password.length() > 256) throw new IllegalArgumentException("PDF password is too long");
        byte[] bytes = file.getBytes().clone();
        try {
            if (bytes.length < 5 || !new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-")) throw new IllegalArgumentException("Only original PDF statements are accepted");
            String text = new PdfTextExtractor().extract(bytes, password);
            return ledger.save(user(a), new CasParser().parse(text));
        } finally { Arrays.fill(bytes, (byte)0); }
    }
    @PostMapping("/demo") public LedgerStore.ImportResult demo(Authentication a) { return demo.load(user(a)); }
    @PostMapping("/demo/reimport") public LedgerStore.ImportResult reimport(Authentication a) { return demo.reimport(user(a)); }
    @GetMapping("/reports/{year}") public ReportService.Report report(Authentication a, @PathVariable int year) { return reports.report(user(a), year); }
    @GetMapping(value="/reports/{year}/csv", produces="text/csv") public ResponseEntity<String> csv(Authentication a, @PathVariable int year) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=capital-gains-" + year + ".csv").body(reports.csv(reports.report(user(a), year)));
    }
    public record Classification(TaxRules.Asset asset) {}
    @PutMapping("/schemes/{id}/classification") public void classify(Authentication a, @PathVariable String id, @RequestBody Classification c) {
        if (c.asset() == null) throw new IllegalArgumentException("Choose an asset class");
        reports.classify(user(a), id, c.asset());
    }
    @GetMapping("/schemes/{id}/comparison") public Map<String,Object> comparison(Authentication a, @PathVariable String id,
            @RequestParam(defaultValue="0.01") BigDecimal gap, @RequestParam(defaultValue="10") int years) {
        return portfolios.comparison(user(a), id, gap, years);
    }
    @GetMapping("/nav/status") public Map<String,Object> navStatus() { return nav.status(); }
}
