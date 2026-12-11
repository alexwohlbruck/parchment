package app.parchment.lib.admin

/** The validation behind the admin editors, as `RoleForm.vue`, `UserEditForm.vue` and `InviteUserForm.vue`. */
object AdminForms {
    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    /** The role id the server stores, from its name. */
    fun roleId(name: String) = name.trim().lowercase().replace(NON_ALPHANUMERIC, "-").trim('-')

    fun isDuplicateRole(name: String, existing: List<String>) = roleId(name).let { it.isNotEmpty() && it in existing }

    /** As zod's `email()`: something@domain.tld, no spaces. */
    fun isEmail(text: String) = EMAIL.matches(text)

    fun canSaveUser(firstName: String, lastName: String, email: String) =
        firstName.isNotBlank() && lastName.isNotBlank() && isEmail(email.trim())

    fun canCreateRole(name: String, existing: List<String>) = roleId(name).isNotEmpty() && !isDuplicateRole(name, existing)

    /** The text a type-to-confirm delete waits for matches exactly. */
    fun confirms(typed: String, value: String) = typed.trim() == value

    /** A role's permissions after one checklist toggle, in the full-set form `PUT /users/roles/:id/permissions` takes. */
    fun toggled(ids: List<String>, id: String, on: Boolean) =
        if (on) (if (id in ids) ids else ids + id) else ids.filter { it != id }
}
