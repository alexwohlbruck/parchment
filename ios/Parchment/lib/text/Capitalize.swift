extension String {
    /// The first letter upper-cased, as the web's `capitalize`.
    var capitalizedFirst: String {
        prefix(1).uppercased() + dropFirst()
    }
}
