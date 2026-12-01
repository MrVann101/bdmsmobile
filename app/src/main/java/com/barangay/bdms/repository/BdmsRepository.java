package com.barangay.bdms.repository;

import android.content.Context;

import androidx.annotation.Nullable;

import com.barangay.bdms.model.*;
import com.barangay.bdms.network.ApiClient;
import com.barangay.bdms.network.ApiService;

import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;

import java.util.List;
import java.util.Map;

public class BdmsRepository {
    private final ApiService apiService;

    public BdmsRepository() {
        this.apiService = ApiClient.getApiService();
    }

    public BdmsRepository(Context context) {
        this.apiService = ApiClient.getApiService(context);
    }

    // === MEMBER 1 ===

    public Call<Map<String, Object>> login(Map<String, String> body) {
        return apiService.login(body);
    }

    public Call<Map<String, Object>> register(Map<String, Object> body) {
        return apiService.register(body);
    }

    public Call<Map<String, Object>> sendOtp(Map<String, String> body) {
        return apiService.sendOtp(body);
    }

    public Call<Map<String, Object>> verifyOtp(Map<String, String> body) {
        return apiService.verifyOtp(body);
    }

    public Call<Profile> getMyProfile() {
        return apiService.getMyProfile();
    }

    public Call<Profile> updateMyProfile(Map<String, Object> body) {
        return apiService.updateMyProfile(body);
    }

    public Call<Profile> uploadAvatar(MultipartBody.Part avatar) {
        return apiService.uploadAvatar(avatar);
    }

    public Call<List<Purok>> getPuroks() {
        return apiService.getPuroks();
    }

    public Call<List<DocumentTypeInfo>> getDocumentTypes() {
        return apiService.getDocumentTypes();
    }

    public Call<List<DocumentRequest>> getDocumentRequests(@Nullable String status) {
        return apiService.getDocumentRequests(status);
    }

    public Call<DocumentRequest> getDocumentRequestDetail(String id) {
        return apiService.getDocumentRequestDetail(id);
    }

    public Call<DocumentRequest> createDocumentRequest(
            RequestBody type,
            RequestBody purpose,
            RequestBody delivery,
            @Nullable RequestBody businessName,
            @Nullable RequestBody businessAddress,
            @Nullable RequestBody businessType,
            MultipartBody.Part clearance
    ) {
        return apiService.createDocumentRequest(
                type,
                purpose,
                delivery,
                businessName,
                businessAddress,
                businessType,
                clearance
        );
    }

    public Call<ResponseBody> downloadCertificate(String id) {
        return apiService.downloadCertificate(id);
    }

    public Call<List<Complaint>> getComplaints() {
        return apiService.getComplaints();
    }

    public Call<Complaint> getComplaintDetail(String id) {
        return apiService.getComplaintDetail(id);
    }

    public Call<Complaint> createComplaint(
            RequestBody category,
            RequestBody description,
            @Nullable List<MultipartBody.Part> photos
    ) {
        return apiService.createComplaint(category, description, photos);
    }

    public Call<List<Announcement>> getAnnouncements() {
        return apiService.getAnnouncements();
    }

    public Call<List<EmergencyReport>> getEmergencyReports() {
        return apiService.getEmergencyReports();
    }

    public Call<EmergencyReport> getEmergencyReportDetail(String id) {
        return apiService.getEmergencyReportDetail(id);
    }

    public Call<EmergencyReport> createEmergencyReportMultipart(
            RequestBody disasterType,
            RequestBody householdMembersAffected,
            RequestBody needsJson,
            @Nullable RequestBody confirmDuplicate,
            @Nullable MultipartBody.Part photo
    ) {
        return apiService.createEmergencyReportMultipart(
                disasterType,
                householdMembersAffected,
                needsJson,
                confirmDuplicate,
                photo
        );
    }

    public Call<EmergencyReport> createEmergencyReport(Map<String, Object> body) {
        return apiService.createEmergencyReport(body);
    }

    public Call<List<Notification>> getMyNotifications() {
        return apiService.getMyNotifications();
    }

    public Call<Notification> markNotificationRead(String id) {
        return apiService.markNotificationRead(id);
    }

    // === MEMBER 2 (Staff Operational Methods: S1-S7, S10) ===

    public Call<DocumentRequest> verifyClearance(String id, Map<String, Object> body) {
        return apiService.verifyClearance(id, body);
    }

    public Call<DocumentRequest> updateDocumentRequest(String id, Map<String, Object> body) {
        return apiService.updateDocumentRequestStatus(id, body);
    }

    public Call<DocumentRequest> createWalkInDocumentRequest(Map<String, Object> body) {
        return apiService.createWalkInDocumentRequest(body);
    }

    public Call<Complaint> resolveComplaint(String id, Map<String, Object> body) {
        return apiService.resolveComplaint(id, body);
    }

    public Call<Announcement> createAnnouncement(Map<String, Object> body) {
        return apiService.createAnnouncement(body);
    }

    public Call<Map<String, List<EmergencyReport>>> getEmergencyReportsGroupedByPurok() {
        return apiService.getEmergencyReportsGroupedByPurok();
    }

    public Call<EmergencyReport> verifyEmergencyReport(String id) {
        return apiService.verifyEmergencyReport(id);
    }

    public Call<List<ReliefDistribution>> getReliefDistributions(String reportId) {
        return apiService.getReliefDistributions(reportId);
    }

    public Call<ReliefDistribution> dispatchRelief(Map<String, Object> body) {
        return apiService.dispatchRelief(body);
    }

    public Call<List<Profile>> searchResidents(@Nullable String query, @Nullable String purok) {
        return apiService.searchResidents(query, purok);
    }

    public Call<WalkInRegistrationResponse> registerWalkInResident(Map<String, Object> body) {
        return apiService.registerWalkInResident(body);
    }

    // === MEMBER 3 (Admin Governance & Configuration) ===

    public Call<List<AuditLog>> getAuditLogs(@Nullable String action, @Nullable String query) {
        return apiService.getAuditLogs(action, query);
    }

    public Call<CertificateTemplate> getCertificateTemplate(String documentType) {
        return apiService.getCertificateTemplate(documentType);
    }

    public Call<CertificateTemplate> updateCertificateTemplateMultipart(
            String documentType,
            RequestBody officialName,
            RequestBody officialTitle,
            @Nullable MultipartBody.Part seal,
            @Nullable MultipartBody.Part signature
    ) {
        return apiService.updateCertificateTemplateMultipart(
                documentType,
                officialName,
                officialTitle,
                seal,
                signature
        );
    }

    public Call<List<Notification>> getAllNotifications(@Nullable String deliveryStatus) {
        return apiService.getAllNotifications(deliveryStatus);
    }

    public Call<Notification> retryNotification(String id) {
        return apiService.retryNotification(id);
    }

    public Call<Notification> cancelNotification(String id) {
        return apiService.cancelNotification(id);
    }

    public Call<List<Profile>> searchAdminUsers(@Nullable String query) {
        return apiService.searchAdminUsers(query);
    }

    public Call<AdminUserCreateResponse> createAdminUser(Map<String, Object> body) {
        return apiService.createAdminUser(body);
    }

    public Call<Profile> updateUserRole(String id, Map<String, String> body) {
        return apiService.updateUserRole(id, body);
    }

    public Call<Profile> updateUserActiveStatus(String id, Map<String, Boolean> body) {
        return apiService.updateUserActiveStatus(id, body);
    }

    public Call<Purok> createPurok(Map<String, String> body) {
        return apiService.createPurok(body);
    }
}
