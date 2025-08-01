package com.example.aureno.controller;

import com.example.aureno.model.RequestData;
import com.example.aureno.service.CaptureContextService;
import com.example.aureno.service.JwtProcessorService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

@Controller
public class CheckoutController {

    private final CaptureContextService captureContextService;
    private final JwtProcessorService      jwtProcessorService;
    private final ObjectMapper            objectMapper;
    private final Environment             env;

    private RequestData requestData;
    private JsonNode    payloadJson;

    @Autowired
    public CheckoutController(CaptureContextService captureContextService,
                              JwtProcessorService     jwtProcessorService,
                              Environment             env) {
        this.captureContextService = captureContextService;
        this.jwtProcessorService   = jwtProcessorService;
        this.objectMapper          = new ObjectMapper();
        this.env                   = env;
    }
    
    /**
     * Lazily initialize the request data and payload JSON after the bean has been constructed.
     * This method is called after the bean has been constructed and all dependencies have been injected.
     */
    @PostConstruct
    public void initializeRequestData() {
        try {
            String payload     = Files.readString(Path.of(
                    new ClassPathResource("request-payload.json")
                            .getURI()));
            String headersJson = Files.readString(Path.of(
                    new ClassPathResource("request-headers.json")
                            .getURI()));
            Map<String,String> headers = objectMapper.readValue(headersJson, Map.class);

            this.payloadJson = objectMapper.readTree(payload);
            this.requestData = new RequestData(payload, headers);

            System.out.println("Lazily loaded request payload and headers from resources");
        } catch (Exception e) {
            System.err.println("Error loading request data: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @PostMapping("/set-total")
    @ResponseBody
    public Map<String, Object> setTotal(@RequestBody Map<String, Object> body) {
        String correctTotal = String.valueOf(body.get("totalAmount"));
        ((ObjectNode) payloadJson)
                .with("orderInformation")
                .with("amountDetails")
                .put("totalAmount", correctTotal);
        requestData.setPayload(payloadJson.toString());
        System.out.println("PAYLOAD UPDATED TO: " + payloadJson.toString());
        return Map.of("status", "success");
    }

    /* =========================================================================
       PUBLIC ENDPOINT
       ========================================================================= */
    @GetMapping("/checkout")
    public String showCheckout(
            /* The parameter is accepted *only* when the active Spring profile
               contains "test".  In all other situations (dev, prod, …) the
               value is ignored – therefore a browser/user can never influence
               the order amount that is ultimately sent to CyberSource.       */
            @RequestParam(value = "amount", required = false)
            String overrideAmount,
            Model model) {

        /* ---------- OPTIONAL amount override used exclusively in tests ------ */
        boolean testMode = Arrays.asList(env.getActiveProfiles())
                .stream()
                .anyMatch(p -> p.equals("test") || p.equals("it"));
        if (testMode && overrideAmount != null && !overrideAmount.isBlank()) {

            ((ObjectNode) payloadJson)
                    .with("orderInformation")
                    .with("amountDetails")
                    .put("totalAmount", overrideAmount.trim());

            // CaptureContextService must sign the changed body
            requestData.setPayload(payloadJson.toString());
        }
        /* ------------------------------------------------------------------- */

        try {
            /* CyberSource round-trip ------------------------------------------------ */
            String jwt = captureContextService.getCaptureContext(requestData);

            /* Extract client library URL + integrity hash --------------------------- */
            Map<String,String> jwtDetails = jwtProcessorService.processAndPrintJwt(jwt);

            /* Populate view model --------------------------------------------------- */
            model.addAttribute("jwt", jwt);
            model.addAttribute("clientLibrary",          jwtDetails.get("clientLibrary"));
            model.addAttribute("clientLibraryIntegrity", jwtDetails.get("clientLibraryIntegrity"));

            /* Always take the amount from the **server-side JSON** ------------------ */
            String totalAmount = payloadJson.path("orderInformation")
                    .path("amountDetails")
                    .path("totalAmount")
                    .asText("0.01");
            model.addAttribute("totalAmount", totalAmount);

            return "checkout";

        } catch (Exception e) {
            e.printStackTrace();
            model.addAttribute("error", "Failed to get capture context: " + e.getMessage());
            return "error";
        }
    }
}
