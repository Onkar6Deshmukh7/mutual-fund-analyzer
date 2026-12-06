CREATE TABLE tax_profile (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    scheme_id VARCHAR(80) NOT NULL REFERENCES scheme(id),
    asset_class VARCHAR(30) NOT NULL,
    PRIMARY KEY(user_id,scheme_id)
);
