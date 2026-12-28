package org.acme.claims.damage;

import java.util.List;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Settings of the health term redaction applied to the claim description before it reaches the damage agent.
 */
@ConfigMapping(prefix = "acme.claims.health-redaction")
public interface HealthRedactionConfig {

    /**
     * Health and medical terms replaced by {@code [redacted]}, matched as whole words (plurals included), ignoring case. English and French.
     */
    @WithDefault("injury,injuries,injured,hurt,pain,painful,ache,aching,whiplash,neck,back pain,fracture,fractured,"
            + "broken bone,sprain,sprained,bruise,bruised,bleeding,concussion,hospital,doctor,nurse,surgery,"
            + "medication,medicine,prescription,diagnosis,symptom,symptoms,illness,disease,therapy,ambulance,"
            + "mal au cou,mal au dos,mal à la tête,mal à l'épaule,cou,épaule,blessure,blessé,blessée,douleur,"
            + "coup du lapin,fracture,entorse,contusion,hématome,saignement,commotion,hôpital,médecin,"
            + "infirmier,infirmière,chirurgie,médicament,ordonnance,diagnostic,symptôme,maladie,thérapie")
    List<String> terms();
}
