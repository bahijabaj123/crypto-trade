package com.cryptotrade.backend.web;

import com.cryptotrade.backend.model.JournalAudit;
import com.cryptotrade.backend.service.AuditService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verification du journal infalsifiable. Routes sous /api/admin/** : reservees au role ADMIN par AuthInterceptor.
 *   GET  /api/admin/audit/verify              : "Integrite OK" ou "alteration a la ligne N"
 *   GET  /api/admin/audit?limite=100          : dernieres lignes de la chaine
 *   POST /api/admin/audit/demo/alterer/{seq}  : DEMO (falsifie une ligne)       } seulement si
 *   POST /api/admin/audit/demo/reinitialiser  : DEMO (vide la chaine)           } app.audit.demo=true
 */
@RestController
@RequestMapping("/api/admin/audit")
public class AuditChaineController {

    private final AuditService audit;
    private final boolean modeDemo;

    public AuditChaineController(AuditService audit, @Value("${app.audit.demo:false}") boolean modeDemo) {
        this.audit = audit;
        this.modeDemo = modeDemo;
    }

    @GetMapping("/verify")
    public Map<String, Object> verifier() {
        AuditService.Verification r = audit.verifier();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", r.ok());
        m.put("total", r.total());
        m.put("premiereAnomalie", r.premiereAnomalie());
        m.put("raison", r.raison());
        m.put("empreinteTete", r.empreinteTete());
        m.put("verifieLe", r.verifieLe());
        m.put("modeDemo", modeDemo);
        return m;
    }

    @GetMapping
    public List<Map<String, Object>> lignes(@RequestParam(defaultValue = "100") int limite) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JournalAudit l : audit.dernieresChainees(limite)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("seq", l.getSeq());
            m.put("horodatage", l.getDate().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
            m.put("acteur", l.getActeur());
            m.put("action", l.getAction());
            m.put("detail", l.getDetails());
            m.put("empreinte", l.getEmpreinte());
            m.put("empreintePrecedente", l.getEmpreintePrecedente());
            out.add(m);
        }
        return out;
    }

    @PostMapping("/demo/alterer/{seq}")
    public Map<String, Object> alterer(@PathVariable long seq) {
        exigerDemo();
        return Map.of("lignesModifiees", audit.alterer(seq, "[MODIFIE A LA MAIN] ligne falsifiee pour la demonstration"));
    }

    @PostMapping("/demo/reinitialiser")
    public Map<String, Object> reinitialiser() {
        exigerDemo();
        audit.reinitialiser();
        audit.enregistrer("REINITIALISATION", "Journal infalsifiable vide pour la demonstration");
        return Map.of("ok", true);
    }

    private void exigerDemo() {
        if (!modeDemo) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Mode demonstration desactive");
    }
}
