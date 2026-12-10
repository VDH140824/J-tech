import { AuthShell, GoogleButton } from "../../components/ui/auth";
import { apiBaseUrl } from "../../services/api";

export function LoginPage() {
  const handleGoogleSignIn = () => {
    window.location.href = `${apiBaseUrl}/oauth2/authorization/google`;
  };

  return (
    <AuthShell
      title="こにちは! Chào mừng bạn đến với J-Tech"
      description="Đăng nhập bằng Google để tiếp tục luyện tập tiếng Nhật cùng J-Tech."
      footer={
        <p
          style={{
            textAlign: "center",
            fontSize: 12,
            color: "rgba(241, 245, 249, 0.78)",
            marginTop: 4,
          }}
        ></p>
      }
    >
      <GoogleButton
        type="button"
        onClick={handleGoogleSignIn}
      >
        Tiếp tục với Google
      </GoogleButton>
    </AuthShell>
  );
}
