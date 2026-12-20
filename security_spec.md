# Security Spec — RotaLucro

## 1. Data Invariants
1. Every document under `/drivers/{userId}` and its subcollections (`rides`, `expenses`, `shifts`) belongs strictly to `userId` (`ownerId == userId == request.auth.uid`).
2. `ownerId` and `createdAt` are immutable after creation; `createdAt` must equal `request.time` on create and `updatedAt` must equal `request.time` on create and update.
3. No shadow/extra fields are allowed (`keys().hasAll(...) && keys().hasOnly(...)` on create, and `affectedKeys().hasOnly(...)` on update).
4. All strings enforce `.size()` limits, all IDs match `^[a-zA-Z0-9_\-]+$` (<= 128 chars), and all numeric metrics enforce realistic min/max boundaries.
5. All writes require verified Google authentication (`request.auth != null && request.auth.token.email_verified == true`).
6. No PII (email, phone, CPF, address) is stored inside Firestore documents; Firebase Auth holds account email.
7. List queries on subcollections explicitly check `request.auth.uid == userId && resource.data.ownerId == request.auth.uid`.

## 2. The "Dirty Dozen" Payloads (Expected: PERMISSION_DENIED)
1. Unauthenticated read on `/drivers/u1/rides/r1`.
2. Cross-user read: user `u2` reading `/drivers/u1/rides/r1`.
3. Cross-user list: user `u2` listing `/drivers/u1/expenses`.
4. Identity spoofing on create: user `u1` creating `/drivers/u1/rides/r1` with `ownerId: "u2"`.
5. Unverified email write: token with `email_verified: false` creating `/drivers/u1`.
6. Shadow field on create: adding `isAdmin: true` to `/drivers/u1`.
7. Shadow field on update: adding `bonus: 999` to `/drivers/u1/rides/r1`.
8. Immutable field tampering: changing `ownerId` or `createdAt` during update.
9. Client timestamp spoofing: setting `createdAt` to a past timestamp instead of `request.time`.
10. Invalid document ID poisoning: ID containing 200+ chars or slashes/symbols.
11. Value poisoning: setting `fare: -50`, `fare: 999999`, or `rating: "purple"` on a ride.
12. String overflow: setting `notes` to a 5,000-character string on a ride or shift.
