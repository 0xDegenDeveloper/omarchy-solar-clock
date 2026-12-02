import SwiftUI

struct PopoverView: View {
    @ObservedObject var model: ClockModel
    @FocusState private var fieldFocused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            header
            if model.editing && !model.suggestions.isEmpty {
                suggestions
            }
            if let error = model.engineError {
                Text(error)
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else if model.snapshot.hasCurve {
                ChartView(model: model)
                statusLine
            } else if !model.hasPlace {
                Text("No location yet. Choose a city, or allow this Mac to share its location.")
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 12)
            } else {
                statusLine
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 12)
        .frame(width: 522)
    }

    @ViewBuilder
    private var statusLine: some View {
        if !model.snapshot.line.isEmpty {
            Text(model.snapshot.line)
                .font(.system(size: 11))
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 8)
        }
    }

    private var header: some View {
        HStack(spacing: 8) {
            if model.editing {
                TextField("City", text: $model.query)
                    .textFieldStyle(.plain)
                    .focused($fieldFocused)
                    .onSubmit { model.commitQuery() }
                    .onChange(of: model.query) { _, _ in model.queryEdited() }
                    .onKeyPress(.escape) { model.cancelEditing(); return .handled }
                    .onKeyPress(.downArrow) { model.moveSuggestion(1); return .handled }
                    .onKeyPress(.upArrow) { model.moveSuggestion(-1); return .handled }
                    .onAppear { fieldFocused = true }
                Button(action: model.useAutomatic) {
                    Image(systemName: "xmark")
                        .frame(width: 16, height: 16)
                }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
                .help("Find this Mac automatically")
            } else {
                Button(action: model.beginEditing) {
                    HStack(spacing: 6) {
                        Image(systemName: "mappin")
                        Text(model.placeTitle)
                            .tracking(1)
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                Spacer(minLength: 8)
                viewToggle("sun", "sun.max")
                viewToggle("moon", "moon")
            }
        }
        .frame(minHeight: 22)
    }

    private func viewToggle(_ name: String, _ symbol: String) -> some View {
        Button { model.pickView(name) } label: {
            Image(systemName: symbol)
                .frame(width: 22, height: 22)
        }
        .buttonStyle(.plain)
        .foregroundStyle(.primary)
        .opacity(model.viewName == name ? 0.9 : 0.35)
        .help(name == "sun" ? "Sun" : "Moon")
    }

    private var suggestions: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(model.suggestions.enumerated()), id: \.element.id) { index, place in
                Button {
                    model.pick(place)
                } label: {
                    HStack(spacing: 8) {
                        Text(place.name)
                        if !place.detail.isEmpty {
                            Text(place.detail)
                                .foregroundStyle(.secondary)
                        }
                        Spacer(minLength: 0)
                    }
                    .font(.system(size: 12))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        RoundedRectangle(cornerRadius: 6)
                            .fill(index == model.suggestionIndex ? Color.primary.opacity(0.12) : .clear)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }
}
