package org.sopt.aepisode.consent.service;

public interface RequiredTermsConsentReader {

    boolean hasCompletedRequiredTerms(Long guardianId);
}
