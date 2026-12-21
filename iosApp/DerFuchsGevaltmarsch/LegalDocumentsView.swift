import SwiftUI
import RuckCore

private struct LegalSheetSelection: Identifiable {
    let docId: LegalDocumentId
    var id: String { docId.name }
}

/// First-launch Legal Software Agreement (EULA), Privacy Policy & Safety Disclaimer gate.
struct LegalAgreementGateView: View {
    let palette: RuckPalette
    let onAccept: () -> Void

    @State private var hasCheckedAgreement: Bool = false
    @State private var inspectingSheet: LegalSheetSelection? = nil

    private var allDocIds: [LegalDocumentId] {
        [
            .safetyDisclaimer,
            .termsOfUse,
            .privacyPolicy,
            .thirdPartyAttributions,
        ]
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        warningCard
                        acknowledgmentsCard
                        fullDocumentsCard
                        acceptanceCheckboxCard

                        // Generous clearance behind the floating primary Accept bar
                        Spacer().frame(height: 96)
                    }
                    .padding(16)
                }
                .background(palette.background.ignoresSafeArea())

                floatingAcceptBar
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    HStack(spacing: 8) {
                        AppHeaderIconBadge(palette: palette, size: 26)
                        Text("Legal Agreement & Safety")
                            .font(.headline.weight(.bold))
                            .foregroundStyle(palette.primaryText)
                    }
                }
            }
            .sheet(item: $inspectingSheet) { selection in
                NavigationStack {
                    LegalDocumentsView(
                        palette: palette,
                        initialDocument: selection.docId,
                        acceptedVersion: 0,
                        acceptedAtEpochMillis: 0
                    )
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) {
                            Button("Done") {
                                inspectingSheet = nil
                            }
                            .fontWeight(.semibold)
                        }
                    }
                }
            }
        }
    }

    private var warningCard: some View {
        let bannerBg = palette.isRedNightVision
            ? Color(red: 0.17, green: 0.03, blue: 0.03)
            : Color.red.opacity(0.14)
        let bannerBorder = palette.isRedNightVision
            ? Color(red: 0.72, green: 0.11, blue: 0.11)
            : Color.red.opacity(0.55)
        let bannerText = palette.isRedNightVision
            ? Color(red: 1.0, green: 0.42, blue: 0.42)
            : palette.primaryText

        return VStack(alignment: .leading, spacing: 6) {
            Text("IMPORTANT — PLEASE REVIEW BEFORE USE")
                .font(.caption.weight(.heavy))
                .foregroundStyle(palette.isRedNightVision ? Color(red: 1.0, green: 0.42, blue: 0.42) : .red)
            Text("Der Fuchs Gevaltmarsch is a weighted load-carriage fitness telemetry tool — not a medical device and not a primary backcountry navigation instrument. Please review the key safety disclosures and full legal agreements below.")
                .font(.caption)
                .foregroundStyle(bannerText)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(bannerBg)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(bannerBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var acknowledgmentsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("KEY ACKNOWLEDGMENTS (\(LegalDocuments.shared.CURRENT_AGREEMENT_LABEL))")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.accent)

            ForEach(Array(LegalDocuments.shared.keyAcknowledgments.enumerated()), id: \.offset) { _, bullet in
                HStack(alignment: .top, spacing: 6) {
                    Text("•")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(palette.accent)
                    Text(bullet)
                        .font(.caption)
                        .foregroundStyle(palette.primaryText)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var fullDocumentsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("READ FULL DOCUMENTS")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.accent)

            ForEach(allDocIds, id: \.name) { docId in
                Button {
                    inspectingSheet = LegalSheetSelection(docId: docId)
                } label: {
                    HStack {
                        Text(docId.fullTitle)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.primaryText)
                            .multilineTextAlignment(.leading)
                        Spacer()
                        Text("Read →")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(palette.accent)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(palette.background)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    .cornerRadius(10)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var acceptanceCheckboxCard: some View {
        Button {
            hasCheckedAgreement.toggle()
        } label: {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: hasCheckedAgreement ? "checkmark.square.fill" : "square")
                    .font(.title3)
                    .foregroundStyle(hasCheckedAgreement ? palette.accent : palette.secondaryText)
                Text("I have read and agree to the Software License Agreement (EULA), Privacy Policy, and Health, Fitness & Navigation Safety Disclaimer.")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(palette.primaryText)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.cardBackground)
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(hasCheckedAgreement ? palette.accent : palette.cardBorder, lineWidth: 1.2)
            )
            .cornerRadius(14)
        }
        .buttonStyle(.plain)
    }

    private var floatingAcceptBar: some View {
        VStack(spacing: 0) {
            Button {
                onAccept()
            } label: {
                Text(hasCheckedAgreement ? "Accept & Continue" : "Check Box Above to Accept")
                    .font(.subheadline.weight(.bold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 13)
                    .background(hasCheckedAgreement ? palette.accent : palette.cardBorder)
                    .foregroundStyle(
                        palette.isRedNightVision
                            ? Color(red: 1.0, green: 0.78, blue: 0.78)
                            : .white
                    )
                    .cornerRadius(12)
            }
            .disabled(!hasCheckedAgreement)
            .padding(12)
            .background(.ultraThinMaterial)
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.cardBorder, lineWidth: 1))
            .cornerRadius(16)
            .padding(.horizontal, 16)
            .padding(.bottom, 10)
        }
    }
}

/// On-demand viewer for Safety Disclaimer, Software License Agreement (EULA),
/// Privacy Policy, and Open-Source & Data Attributions.
struct LegalDocumentsView: View {
    let palette: RuckPalette
    let acceptedVersion: Int32
    let acceptedAtEpochMillis: Int64

    @State private var selectedDocId: LegalDocumentId

    private var allDocIds: [LegalDocumentId] {
        [
            .safetyDisclaimer,
            .termsOfUse,
            .privacyPolicy,
            .thirdPartyAttributions,
        ]
    }

    init(
        palette: RuckPalette,
        initialDocument: LegalDocumentId = .safetyDisclaimer,
        acceptedVersion: Int32 = 0,
        acceptedAtEpochMillis: Int64 = 0
    ) {
        self.palette = palette
        self.acceptedVersion = acceptedVersion
        self.acceptedAtEpochMillis = acceptedAtEpochMillis
        _selectedDocId = State(initialValue: initialDocument)
    }

    private var activeDocument: LegalDocument {
        LegalDocuments.shared.documentFor(id: selectedDocId)
    }

    private var formattedAcceptedDate: String? {
        guard acceptedAtEpochMillis > 0 else { return nil }
        let date = Date(timeIntervalSince1970: Double(acceptedAtEpochMillis) / 1000.0)
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: date)
    }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(allDocIds, id: \.name) { docId in
                        let isSelected = docId == selectedDocId
                        Button {
                            selectedDocId = docId
                        } label: {
                            Text(docId.shortTabLabel)
                                .font(.caption.weight(isSelected ? .bold : .medium))
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .background(isSelected ? palette.accent : palette.cardBackground)
                                .foregroundStyle(
                                    isSelected
                                        ? (palette.isRedNightVision ? Color(red: 1.0, green: 0.80, blue: 0.80) : .white)
                                        : palette.primaryText
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 16)
                                        .stroke(isSelected ? palette.accent : palette.cardBorder, lineWidth: 1)
                                )
                                .cornerRadius(16)
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
            }
            .background(palette.background)

            Divider().overlay(palette.cardBorder)

            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(activeDocument.title)
                            .font(.subheadline.weight(.heavy))
                            .foregroundStyle(palette.accent)
                        Text(activeDocument.subtitle)
                            .font(.caption)
                            .foregroundStyle(palette.primaryText)
                            .fixedSize(horizontal: false, vertical: true)
                        Text(statusSummary)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(palette.secondaryText)
                            .padding(.top, 2)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.cardBackground)
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.accent.opacity(0.4), lineWidth: 1))
                    .cornerRadius(14)

                    ForEach(Array(activeDocument.sections.enumerated()), id: \.offset) { _, section in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(section.heading)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(palette.accent)
                            Text(section.body)
                                .font(.caption)
                                .foregroundStyle(palette.primaryText)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(14)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.cardBackground)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
                        .cornerRadius(14)
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
        }
        .navigationTitle("Legal & Disclaimers")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var statusSummary: String {
        var text = "Document \(activeDocument.version)"
        if acceptedVersion >= LegalDocuments.shared.CURRENT_AGREEMENT_VERSION {
            text += " • Accepted"
            if let date = formattedAcceptedDate {
                text += " on \(date)"
            }
        }
        return text
    }
}
