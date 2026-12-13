package ec.edu.uce.meditrack.referrals.adapters.web;

import jakarta.validation.constraints.NotBlank;

/**
 * Body of {@code POST /api/v1/referrals/{id}/return} (schema ReturnReferralRequest of
 * openapi.yaml). The reason is required; its length is a rule of the domain.
 */
record ReturnReferralRequest(@NotBlank String reason) {}
