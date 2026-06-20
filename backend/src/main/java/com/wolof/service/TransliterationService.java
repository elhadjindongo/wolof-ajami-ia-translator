package com.wolof.service;

import com.wolof.dataset.WolofDatasetGenerator;
import com.wolof.dto.TransliterationRequest;
import com.wolof.dto.TransliterationResponse;
import com.wolof.model.WolofPhrase;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * ============================================================
 *  SERVICE DE TRANSLITTÉRATION
 * ============================================================
 *
 * Contient la logique principale de translittération.
 * Actuellement basé sur des règles linguistiques.
 *
 * TODO (Phase 2) : Remplacer par un vrai modèle Seq2Seq DJL
 * ============================================================
 */
@Service
@Slf4j  // Lombok génère un logger : log.info(), log.debug(), etc.
public class TransliterationService {

    // Injecté par Spring (constructeur injection = bonne pratique)
    private final WolofDatasetGenerator generator;

    public TransliterationService(WolofDatasetGenerator generator) {
        this.generator = generator;
    }

    /**
     * Point d'entrée principal : reçoit la requête, dispatche selon la direction.
     *
     * @param request contient le texte et la direction
     * @return réponse avec le texte translittéré + données d'attention
     */
    public TransliterationResponse transliterate(TransliterationRequest request) {
        long startTime = System.currentTimeMillis();

        log.debug("Translittération: '{}' [{}]", request.getText(), request.getDirection());

        // Tokeniser le texte source (découper par espaces)
        List<String> srcTokens = tokenize(request.getText());

        // Appliquer la translittération selon la direction
        String outputText = switch (request.getDirection()) {
            case "lat2off"   -> generator.toOfficiel(request.getText());
            case "off2lat"   -> generator.toLatinFromOfficiel(request.getText());
            case "lat2ajami" -> generator.toAjami(request.getText());
            default          -> request.getText(); // Ne devrait pas arriver (validé en amont)
        };

        // Tokeniser le texte cible
        List<String> tgtTokens = tokenize(outputText);

        // Calculer les scores d'attention pour chaque paire de tokens
        List<Double> attentionScores = computeAttentionScores(srcTokens, tgtTokens);

        long processingTime = System.currentTimeMillis() - startTime;

        log.debug("Résultat: '{}' en {}ms", outputText, processingTime);

        return TransliterationResponse.builder()
            .input(request.getText())
            .output(outputText)
            .direction(request.getDirection())
            .tokensSrc(srcTokens)
            .tokensTgt(tgtTokens)
            .attentionScores(attentionScores)
            .processingTimeMs(processingTime)
            .build();
    }

    /**
     * Retourne les statistiques du dataset généré.
     * Utilisé par l'endpoint GET /api/dataset/stats
     */
    public DatasetStats getDatasetStats() {
        List<WolofPhrase> dataset = generator.generateDataset();
        return new DatasetStats(
            dataset.size(),
            countUniqueTokens(dataset),
            "règles linguistiques CLAD"
        );
    }

    /**
     * Retourne un aperçu des premières phrases du dataset.
     * Utile pour vérifier la qualité des données depuis Angular.
     *
     * @param limit nombre d'exemples à retourner
     */
    public List<WolofPhrase> getDatasetSample(int limit) {
        List<WolofPhrase> dataset = generator.generateDataset();
        return dataset.subList(0, Math.min(limit, dataset.size()));
    }

    // -------------------------------------------------------
    // MÉTHODES PRIVÉES
    // -------------------------------------------------------

    /**
     * Découpe un texte en tokens (mots).
     * Ex : "Maa ngi dem" → ["Maa", "ngi", "dem"]
     */
    private List<String> tokenize(String text) {
        return List.of(text.trim().split("\\s+"));
    }

    /**
     * Calcule les scores d'attention pour chaque paire source→cible.
     * Aligne les tokens source et cible de façon simple.
     */
    private List<Double> computeAttentionScores(List<String> src, List<String> tgt) {
        List<Double> scores = new ArrayList<>();
        int maxLen = Math.max(src.size(), tgt.size());

        for (int i = 0; i < maxLen; i++) {
            String srcTok = i < src.size() ? src.get(i) : "";
            String tgtTok = i < tgt.size() ? tgt.get(i) : "";
            scores.add(generator.computeAttentionScore(srcTok, tgtTok));
        }
        return scores;
    }

    /** Compte le nombre de tokens uniques dans tout le dataset */
    private int countUniqueTokens(List<WolofPhrase> dataset) {
        return (int) dataset.stream()
            .flatMap(p -> List.of(p.getLatin().split("\\s+")).stream())
            .distinct()
            .count();
    }

    /** Record interne pour les stats du dataset */
    public record DatasetStats(int totalPhrases, int uniqueTokens, String method) {}
}
