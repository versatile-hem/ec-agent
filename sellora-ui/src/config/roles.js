// Roles. The server only knows ADMIN and SELLER today, and both are treated as OWNER here.
// Every route carries the roles allowed to open it, so a real role field can be wired in later in one place (roleOf).

export const ROLES = { OWNER: 'OWNER', ACCOUNTANT: 'ACCOUNTANT', PACKER: 'PACKER' }

/** The signed-in person's role. Everyone is OWNER for now. */
export const roleOf = () => ROLES.OWNER

export const canAccess = (role, allowed) => !allowed || allowed.length === 0 || allowed.includes(role)
