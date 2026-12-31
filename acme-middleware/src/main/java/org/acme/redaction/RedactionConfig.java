package org.acme.redaction;

import java.util.List;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Settings of the redaction applied before a text reaches a model.
 */
@ConfigMapping(prefix = "acme.redaction")
public interface RedactionConfig {

    /**
     * Terms replaced by a placeholder, matched as whole words (plurals included), ignoring case. The default is the list of health and medical terms, English and French.
     */
    @WithDefault("injury,injuries,injured,hurt,pain,painful,ache,aching,whiplash,neck,back pain,fracture,fractured,"
            + "broken bone,sprain,sprained,bruise,bruised,bleeding,concussion,hospital,doctor,nurse,surgery,"
            + "medication,medicine,prescription,diagnosis,symptom,symptoms,illness,disease,therapy,ambulance,"
            + "mal au cou,mal au dos,mal à la tête,mal à l'épaule,cou,épaule,blessure,blessé,blessée,douleur,"
            + "coup du lapin,fracture,entorse,contusion,hématome,saignement,commotion,hôpital,médecin,"
            + "infirmier,infirmière,chirurgie,médicament,ordonnance,diagnostic,symptôme,maladie,thérapie")
    List<String> terms();
}
