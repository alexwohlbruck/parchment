import MapLibre
import UIKit

/// Google's mark beside the attribution button while Photorealistic 3D Tiles draw, as the Map Tiles API's policies
/// require; the tiles' data credits are in the attribution sheet.
final class PhotorealisticMark {
    private let label = UILabel()

    func install(on mapView: MLNMapView) {
        label.text = "Google"
        label.font = .systemFont(ofSize: 13, weight: .medium)
        label.textColor = .white
        label.layer.shadowColor = UIColor.black.cgColor
        label.layer.shadowOpacity = 0.7
        label.layer.shadowRadius = 1.5
        label.layer.shadowOffset = .zero
        label.isHidden = true
        label.translatesAutoresizingMaskIntoConstraints = false
        mapView.addSubview(label)
        NSLayoutConstraint.activate([
            label.leadingAnchor.constraint(equalTo: mapView.attributionButton.trailingAnchor, constant: 6),
            label.centerYAnchor.constraint(equalTo: mapView.attributionButton.centerYAnchor),
        ])
    }

    func show(credits: [String]) {
        label.isHidden = credits.isEmpty
    }
}
