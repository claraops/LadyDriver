import { useNavigate } from "react-router";
import { Car, Shield, Users } from "lucide-react";

export function Onboarding() {
  const navigate = useNavigate();

  return (
    <div className="min-h-screen bg-white flex flex-col">
      {/* Header */}
      <div className="bg-gradient-to-b from-[#1E88E5] to-[#1565C0] pt-12 pb-20 px-6 text-center">
        <div className="flex justify-center mb-6">
          <div className="w-20 h-20 bg-white rounded-full flex items-center justify-center">
            <Car className="w-10 h-10 text-[#1E88E5]" />
          </div>
        </div>
        <h1 className="text-3xl font-bold text-white mb-2">SafeRide</h1>
        <p className="text-white/90 text-lg">Pour Femmes, Par Femmes</p>
      </div>

      {/* Features */}
      <div className="flex-1 px-6 py-8 -mt-10">
        <div className="bg-white rounded-2xl shadow-lg p-6 mb-6">
          <div className="space-y-6">
            <div className="flex items-start gap-4">
              <div className="w-12 h-12 bg-[#1E88E5]/10 rounded-full flex items-center justify-center flex-shrink-0">
                <Shield className="w-6 h-6 text-[#1E88E5]" />
              </div>
              <div>
                <h3 className="font-semibold text-gray-900 mb-1">100% Sécurisé</h3>
                <p className="text-gray-600 text-sm">
                  Toutes nos chauffeurs sont vérifiées et certifiées
                </p>
              </div>
            </div>

            <div className="flex items-start gap-4">
              <div className="w-12 h-12 bg-[#1E88E5]/10 rounded-full flex items-center justify-center flex-shrink-0">
                <Users className="w-6 h-6 text-[#1E88E5]" />
              </div>
              <div>
                <h3 className="font-semibold text-gray-900 mb-1">Communauté Féminine</h3>
                <p className="text-gray-600 text-sm">
                  Un espace exclusif pour les femmes
                </p>
              </div>
            </div>

            <div className="flex items-start gap-4">
              <div className="w-12 h-12 bg-[#1E88E5]/10 rounded-full flex items-center justify-center flex-shrink-0">
                <Car className="w-6 h-6 text-[#1E88E5]" />
              </div>
              <div>
                <h3 className="font-semibold text-gray-900 mb-1">Service Premium</h3>
                <p className="text-gray-600 text-sm">
                  Des véhicules propres et confortables
                </p>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* CTA Buttons */}
      <div className="px-6 pb-8 space-y-3">
        <button
          onClick={() => navigate("/signup")}
          className="w-full bg-[#1E88E5] text-white py-4 rounded-full font-semibold text-lg shadow-lg hover:bg-[#1565C0] transition-colors"
        >
          Créer un compte
        </button>
        <button
          onClick={() => navigate("/login")}
          className="w-full bg-white border-2 border-[#1E88E5] text-[#1E88E5] py-4 rounded-full font-semibold text-lg hover:bg-gray-50 transition-colors"
        >
          Se connecter
        </button>
      </div>
    </div>
  );
}
