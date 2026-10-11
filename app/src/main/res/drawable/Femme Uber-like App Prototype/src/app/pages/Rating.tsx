import { useState } from "react";
import { useNavigate } from "react-router";
import { Star, CheckCircle } from "lucide-react";

export function Rating() {
  const navigate = useNavigate();
  const [rating, setRating] = useState(0);
  const [hoveredRating, setHoveredRating] = useState(0);
  const [comment, setComment] = useState("");
  const [selectedTags, setSelectedTags] = useState<string[]>([]);

  const tags = [
    "Conduite agréable",
    "Ponctuelle",
    "Véhicule propre",
    "Très aimable",
    "Trajet rapide",
    "Musique agréable",
  ];

  const toggleTag = (tag: string) => {
    setSelectedTags(prev =>
      prev.includes(tag) ? prev.filter(t => t !== tag) : [...prev, tag]
    );
  };

  const handleSubmit = () => {
    // Simulate submitting rating
    navigate("/home");
  };

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Success Header */}
      <div className="bg-gradient-to-b from-[#1E88E5] to-[#1565C0] px-6 py-12 text-center">
        <div className="flex justify-center mb-4">
          <div className="w-20 h-20 bg-white rounded-full flex items-center justify-center">
            <CheckCircle className="w-12 h-12 text-green-500" />
          </div>
        </div>
        <h1 className="text-2xl font-bold text-white mb-2">
          Course terminée !
        </h1>
        <p className="text-white/90">
          Merci d'avoir voyagé avec SafeRide
        </p>
      </div>

      {/* Content */}
      <div className="flex-1 px-6 py-6 -mt-6">
        <div className="bg-white rounded-2xl shadow-lg p-6">
          {/* Trip Summary */}
          <div className="text-center mb-6 pb-6 border-b border-gray-200">
            <p className="text-gray-600 mb-2">Prix total</p>
            <p className="text-4xl font-bold text-[#1E88E5]">€8.50</p>
          </div>

          {/* Driver Info */}
          <div className="flex items-center gap-4 mb-6">
            <div className="w-16 h-16 bg-gradient-to-br from-[#1E88E5] to-[#1565C0] rounded-full flex items-center justify-center">
              <span className="text-white text-2xl font-semibold">SL</span>
            </div>
            <div>
              <h3 className="text-lg font-semibold text-gray-900">Sarah Leroy</h3>
              <p className="text-gray-600">Renault Clio • AB-123-CD</p>
            </div>
          </div>

          {/* Rating */}
          <div className="mb-6">
            <p className="text-center font-medium text-gray-900 mb-4">
              Comment s'est passée votre course ?
            </p>
            <div className="flex justify-center gap-2">
              {[1, 2, 3, 4, 5].map((star) => (
                <button
                  key={star}
                  onClick={() => setRating(star)}
                  onMouseEnter={() => setHoveredRating(star)}
                  onMouseLeave={() => setHoveredRating(0)}
                  className="transition-transform hover:scale-110"
                >
                  <Star
                    className={`w-12 h-12 ${
                      star <= (hoveredRating || rating)
                        ? "text-yellow-400 fill-yellow-400"
                        : "text-gray-300"
                    }`}
                  />
                </button>
              ))}
            </div>
          </div>

          {/* Tags */}
          {rating > 0 && (
            <div className="mb-6">
              <p className="font-medium text-gray-900 mb-3">
                Qu'avez-vous apprécié ?
              </p>
              <div className="flex flex-wrap gap-2">
                {tags.map((tag) => (
                  <button
                    key={tag}
                    onClick={() => toggleTag(tag)}
                    className={`px-4 py-2 rounded-full text-sm font-medium transition-colors ${
                      selectedTags.includes(tag)
                        ? "bg-[#1E88E5] text-white"
                        : "bg-gray-100 text-gray-700 hover:bg-gray-200"
                    }`}
                  >
                    {tag}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Comment */}
          {rating > 0 && (
            <div className="mb-6">
              <p className="font-medium text-gray-900 mb-3">
                Commentaire (optionnel)
              </p>
              <textarea
                value={comment}
                onChange={(e) => setComment(e.target.value)}
                className="w-full px-4 py-3 border border-gray-300 rounded-xl focus:outline-none focus:ring-2 focus:ring-[#1E88E5] focus:border-transparent resize-none"
                rows={3}
                placeholder="Partagez votre expérience..."
              />
            </div>
          )}

          {/* Submit Button */}
          <button
            onClick={handleSubmit}
            disabled={rating === 0}
            className={`w-full py-4 rounded-full font-semibold text-lg shadow-lg transition-colors ${
              rating > 0
                ? "bg-[#1E88E5] text-white hover:bg-[#1565C0]"
                : "bg-gray-300 text-gray-500 cursor-not-allowed"
            }`}
          >
            {rating > 0 ? "Envoyer l'évaluation" : "Sélectionnez une note"}
          </button>

          {/* Skip Button */}
          <button
            onClick={() => navigate("/home")}
            className="w-full py-3 text-gray-600 font-medium hover:text-gray-900 mt-2"
          >
            Passer
          </button>
        </div>
      </div>
    </div>
  );
}
