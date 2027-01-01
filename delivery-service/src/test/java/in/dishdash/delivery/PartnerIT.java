package in.dishdash.delivery;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import in.dishdash.common.error.AppException;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.TestAuth;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class PartnerIT extends DeliveryTest {
    JsonNode mine(Rider r) {
        return api.as(r.token()).get(ME + "/profile").expect(200).json();
    }

    @Test
    void registersPendingAndOffline() {
        JsonNode p = mine(pending());
        assertThat(p.path("phone").asString()).isEqualTo("+919848022338");
        assertThat(p.path("vehicleNumber").asString()).isEqualTo("AP39AB1234");
        assertThat(p.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(p.path("isOnline").asBoolean(true)).isFalse();
        assertThat(p.propertyNames()).doesNotContain("userId", "lastLatitude");
    }

    @Test
    void checksTheDetails() {
        String t = rider(UUID.randomUUID());
        String url = ME + "/profile";
        api.as(t).post(url, profile("vehicleNumber", null)).expect(400, "INVALID_VEHICLE_NUMBER");
        api.as(t).post(url, profile("vehicleType", "BICYCLE")).expect(400, "INVALID_VEHICLE_NUMBER");
        api.as(t).post(url, profile("phone", "123")).expect(400, "INVALID_PHONE");
        api.as(t).post(url, profile("vehicleType", "CAR")).expect(400, "VALIDATION_ERROR");
        api.as(t).post(url, profile("name", "S")).expect(400, "VALIDATION_ERROR");
        api.as(t).post(url, profile("status", "ACTIVE")).expect(400, "VALIDATION_ERROR");
        api.as(t).get(url).expect(404, "PARTNER_NOT_FOUND");
        api.as(t).post(url, profile("vehicleType", "BICYCLE", "vehicleNumber", null)).expect(201);
    }

    @Test
    void oneProfilePerAccountEvenWhenSubmittedTwiceAtOnce() {
        String t = rider(UUID.randomUUID());
        var r = together(
                () -> api.as(t).post(ME + "/profile", profile()), () -> api.as(t).post(ME + "/profile", profile()));
        assertThat(r).extracting(Api.Response::status).containsExactlyInAnyOrder(201, 409);
        r.stream().filter(x -> x.status() == 409).forEach(x -> x.expect(409, "PARTNER_ALREADY_REGISTERED"));
    }

    @Test
    void approvalNeedsTheDocuments() {
        Rider r = pending();
        JsonNode e = act(ops, r, "approve").expect(409, "DOCUMENTS_MISSING").json();
        assertThat(e.path("error").path("details").path("missing").toString())
                .isEqualTo("[\"ID_PROOF\",\"DRIVING_LICENCE\",\"VEHICLE_RC\"]");
        attach(r, "ID_PROOF").expect(200);
        act(ops, r, "approve").expect(409);
        attach(r, "DRIVING_LICENCE").expect(200);
        attach(r, "VEHICLE_RC").expect(200);
        assertThat(act(ops, r, "approve").expect(200).json().path("status").asString()).isEqualTo("ACTIVE");
        assertThat(published("delivery.partner.approved").getFirst().path("userId").asString())
                .isEqualTo(r.userId().toString());
        api.as(r.token()).patch(ME + "/profile", profile("name", "Other")).expect(409, "INVALID_STATE");
    }

    @Test
    void aRejectedPartnerCorrectsAndResubmits() {
        Rider r = pending();
        act(ops, r, "reject", "reason", "x").expect(400, "VALIDATION_ERROR");
        act(ops, r, "reject", "reason", "Photo of licence is blurry").expect(200);
        assertThat(mine(r).path("statusReason").asString()).isEqualTo("Photo of licence is blurry");
        JsonNode p = api.as(r.token())
                .patch(ME + "/profile", profile("vehicleType", "BICYCLE", "vehicleNumber", null))
                .expect(200)
                .json();
        assertThat(p.path("vehicleNumber").isNull()).isTrue();
        p = api.as(r.token()).post(ME + "/profile/resubmit").expect(200).json();
        assertThat(p.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(p.path("statusReason").isNull()).isTrue();
        api.as(r.token()).post(ME + "/profile/resubmit").expect(409, "INVALID_STATE");
        attach(r, "ID_PROOF").expect(200);
        act(ops, r, "approve").expect(200);
        assertThat(audited("delivery_partner."))
                .extracting(a -> a.path("action").asString())
                .containsExactly("delivery_partner.rejected", "delivery_partner.approved");
        assertThat(published("delivery.partner.resubmitted")).hasSize(1);
    }

    @Test
    void permissionsAndAccountTypesAreKeptApart() {
        Rider r = pending();
        String viewer = TestAuth.admin("RESTAURANT_VERIFICATION_ADMIN");
        act(viewer, r, "approve").expect(403);
        api.as(viewer).get(ADMIN).expect(403);
        String customer = TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER);
        api.as(customer).get(ME + "/profile").expect(403);
        api.as(customer).get(ADMIN).expect(403);
        api.as(TestAuth.token(UUID.randomUUID(), UserType.RESTAURANT_STAFF)).get(ME + "/jobs/available").expect(403);
        api.get(ME + "/profile").expect(401);
        api.as(r.token()).get("/internal/partners/available-count").expect(401);
    }

    @Test
    void adminsListAndFilter() {
        Rider waiting = pending();
        approved();
        assertThat(api.as(ops).get(ADMIN).expect(200).json().path("total").asInt()).isEqualTo(2);
        JsonNode found = api.as(ops).get(ADMIN + "?status=PENDING_VERIFICATION&q=sur").expect(200).json();
        assertThat(found.path("total").asInt()).isEqualTo(1);
        assertThat(found.path("items").get(0).path("id").asString()).isEqualTo(waiting.id());
        assertThat(api.as(ops).get(ADMIN + "?q=%25").expect(200).json().path("total").asInt()).isZero();
        api.as(ops).get(ADMIN + "?status=BOGUS").expect(400);
        api.as(ops).get(ADMIN + "/" + UUID.randomUUID()).expect(404, "PARTNER_NOT_FOUND");
    }

    @Test
    void goingOnlineNeedsApprovalAndALocation() {
        goOnline(pending(), NEARBY_LAT).expect(409, "PARTNER_NOT_ACTIVE");
        Rider r = approved();
        api.as(r.token()).put(ME + "/online", body("isOnline", true)).expect(400, "LOCATION_REQUIRED");
        api.as(r.token()).put(ME + "/online", body("isOnline", true, "latitude", 99, "longitude", 80)).expect(400);
        assertThat(goOnline(r, NEARBY_LAT).expect(200).json().path("isOnline").asBoolean()).isTrue();
        assertThat(api.as(r.token()).put(ME + "/online", body("isOnline", false)).expect(200).json()
                        .path("isOnline").asBoolean(true))
                .isFalse();
    }

    // ── documents

    @Test
    void attachesReplacesAndDeletesTheOldFile() {
        Rider r = pending();
        UUID first = upload(r, "image/png");
        JsonNode d = attach(r, "VEHICLE_RC", first).expect(200).json();
        assertThat(d.propertyNames()).containsExactlyInAnyOrder("kind", "contentType", "uploadedAt");
        attach(r, "VEHICLE_RC", first).expect(200);
        verify(media, org.mockito.Mockito.never()).remove(first);
        doThrow(AppException.unavailable()).when(media).remove(first);
        assertThat(attach(r, "VEHICLE_RC", upload(r, "application/pdf")).expect(200).json()
                        .path("contentType").asString())
                .isEqualTo("application/pdf");
        verify(media).remove(first);
        assertThat(count("delivery.partner_documents")).isEqualTo(1);
        assertThat(api.as(r.token()).get(ME + "/documents").expect(200).json().path("items").size()).isEqualTo(1);
    }

    @Test
    void refusesUploadsThatAreNotReadyOrNotTheirs() {
        Rider r = pending();
        UUID foreign = UUID.randomUUID();
        when(media.assertReady(foreign, r.userId(), "partner-document"))
                .thenThrow(AppException.notFound("UPLOAD_NOT_FOUND", "Upload not found"));
        attach(r, "ID_PROOF", foreign).expect(404, "UPLOAD_NOT_FOUND");
        attach(r, "PASSPORT").expect(400, "BAD_REQUEST");
        attach(r, "ID_PROOF", null).expect(400, "VALIDATION_ERROR");
        UUID stranger = UUID.randomUUID();
        attach(new Rider(stranger, "", rider(stranger)), "ID_PROOF").expect(404, "PARTNER_NOT_FOUND");
    }

    @Test
    void viewingAnIdIsForVerifiersAndAudited() {
        Rider r = pending();
        when(media.viewUrl(org.mockito.ArgumentMatchers.any(), anyString(), anyInt()))
                .thenReturn(new ViewUrl("http://files/x?sig", Instant.parse("2026-11-09T12:00:00Z")));
        String path = ADMIN + "/" + r.id() + "/documents";
        api.as(ops).get(path + "/ID_PROOF/view").expect(404, "DOCUMENT_NOT_FOUND");
        api.as(r.token()).get(ME + "/documents/ID_PROOF/view").expect(404, "DOCUMENT_NOT_FOUND");
        UUID upload = upload(r, "image/png");
        attach(r, "ID_PROOF", upload).expect(200);
        assertThat(api.as(r.token()).get(ME + "/documents/ID_PROOF/view").expect(200).json().toString())
                .isEqualTo("{\"url\":\"http://files/x?sig\",\"expiresAt\":\"2026-11-09T12:00:00.000Z\"}");

        String outsider = TestAuth.admin("RESTAURANT_VERIFICATION_ADMIN");
        api.as(outsider).get(path).expect(403);
        api.as(outsider).get(path + "/ID_PROOF/view").expect(403);
        assertThat(audited("delivery_partner.document_viewed")).isEmpty();

        UUID adminId = UUID.randomUUID();
        String verifier = TestAuth.admin(adminId, "DELIVERY_OPERATIONS_ADMIN");
        assertThat(api.as(verifier).get(path).expect(200).json().path("items").size()).isEqualTo(1);
        api.as(verifier).get(path + "/ID_PROOF/view").expect(200);
        JsonNode a = audited("delivery_partner.document_viewed").getFirst();
        assertThat(a.path("actorId").asString()).isEqualTo(adminId.toString());
        assertThat(a.path("targetId").asString()).isEqualTo(r.id());
        assertThat(a.path("metadata").path("kind").asString()).isEqualTo("ID_PROOF");
        verify(media, org.mockito.Mockito.times(2)).viewUrl(eq(upload), eq("http://localhost"), eq(120));
    }
}
